package com.example.mpazpro.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mpazpro.data.local.MpazDatabase
import com.example.mpazpro.data.repository.ActividadEstudianteRepository
import com.example.mpazpro.model.ResolverActividadUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ResolverActividadViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val repository = ActividadEstudianteRepository(
        MpazDatabase.obtenerInstancia(application),
        soloVisibles = true
    )

    private val _uiState = MutableStateFlow(
        ResolverActividadUiState()
    )

    val uiState = _uiState.asStateFlow()

    private var contexto: Pair<Long, Long>? = null
    private var cargaJob: Job? = null
    private var continuacionJob: Job? = null
    private var progresoJob: Job? = null

    fun cargar(
        estudianteId: Long,
        actividadId: Long,
        forzar: Boolean = false
    ) {
        val nuevoContexto = estudianteId to actividadId

        if (contexto == nuevoContexto && !forzar) return

        cargaJob?.cancel()
        continuacionJob?.cancel()
        progresoJob?.cancel()
        contexto = nuevoContexto
        _uiState.value = ResolverActividadUiState()

        cargaJob = viewModelScope.launch {
            try {
                val detalle = repository.obtenerActividad(
                    estudianteId = estudianteId,
                    actividadId = actividadId
                )

                if (detalle == null) {
                    _uiState.value = ResolverActividadUiState(
                        cargando = false,
                        mensaje = "Esta actividad no está disponible para tu curso."
                    )
                    return@launch
                }

                val (actividad, intento) = detalle

                _uiState.value = ResolverActividadUiState(
                    actividad = actividad,
                    respuestaSeleccionada = intento?.respuestaElegida ?: -1,
                    intento = intento,
                    explicacion = repository.obtenerExplicacion(estudianteId, actividadId),
                    cargando = false
                )
                observarProgreso(estudianteId, actividad.asignaturaId)
                actualizarContinuacion()
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                _uiState.value = ResolverActividadUiState(
                    cargando = false,
                    mensaje = "No se pudo cargar la actividad."
                )
            }
        }
    }

    private fun observarProgreso(estudianteId: Long, asignaturaId: String) {
        progresoJob = viewModelScope.launch {
            try {
                repository.observarProgresoAsignatura(estudianteId, asignaturaId).collect { progreso ->
                    _uiState.update { it.copy(progresoAsignatura = progreso, errorProgreso = false) }
                }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                _uiState.update { it.copy(errorProgreso = true) }
            }
        }
    }

    fun actualizarContinuacion() {
        val contextoActual = contexto ?: return
        if (_uiState.value.intento?.finalizada != true) return
        continuacionJob?.cancel()
        _uiState.update { it.copy(cargandoContinuacion = true, errorContinuacion = false) }
        continuacionJob = viewModelScope.launch {
            try {
                val siguiente = repository.obtenerSiguienteActividad(contextoActual.first, contextoActual.second)
                if (contexto == contextoActual) {
                    _uiState.update { it.copy(siguienteActividadId = siguiente, cargandoContinuacion = false) }
                }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                if (contexto == contextoActual) {
                    _uiState.update { it.copy(cargandoContinuacion = false, errorContinuacion = true) }
                }
            }
        }
    }

    fun reintentarProgreso() {
        val (estudianteId, _) = contexto ?: return
        val actividad = _uiState.value.actividad ?: return
        if (_uiState.value.enviando) return
        progresoJob?.cancel()
        _uiState.update { it.copy(errorProgreso = false) }
        observarProgreso(estudianteId, actividad.asignaturaId)
    }

    fun recargar() {
        if (_uiState.value.enviando) return
        contexto?.let { cargar(it.first, it.second, forzar = true) }
    }

    fun seleccionarRespuesta(indice: Int) {
        val actual = _uiState.value

        if (
            indice !in 0..3 ||
            actual.cargando ||
            actual.enviando ||
            (actual.intento != null && !actual.reintentando)
        ) return

        _uiState.update {
            it.copy(
                respuestaSeleccionada = indice,
                mensaje = null
            )
        }
    }

    fun reintentar() {
        val actual = _uiState.value
        if (actual.enviando || actual.intento?.finalizada != false) return
        _uiState.update {
            it.copy(reintentando = true, respuestaSeleccionada = -1, mensaje = null)
        }
    }

    fun enviarRespuesta() {
        val actual = _uiState.value
        val actividad = actual.actividad ?: return
        val contextoEnvio = contexto ?: return
        val estudianteId = contextoEnvio.first
        if (contextoEnvio.second != actividad.id) return

        if (
            actual.cargando ||
            actual.enviando ||
            (actual.intento != null && !actual.reintentando)
        ) return

        if (actual.respuestaSeleccionada !in 0..3) {
            _uiState.update {
                it.copy(
                    mensaje = "Selecciona una alternativa antes de enviar."
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                enviando = true,
                mensaje = null
            )
        }

        viewModelScope.launch {
            try {
                val intento = repository.enviarRespuesta(
                    estudianteId = estudianteId,
                    actividadId = actividad.id,
                    respuestaElegida = actual.respuestaSeleccionada,
                    intentosPrevios = actual.intento?.numero ?: 0
                )

                // La respuesta ya está persistida: un fallo al leer la explicación no debe
                // presentarse como fallo de guardado ni habilitar otro envío.
                val explicacion = try {
                    repository.obtenerExplicacion(estudianteId, actividad.id)
                } catch (cancelacion: CancellationException) {
                    throw cancelacion
                } catch (_: Exception) {
                    null
                }
                if (contexto != contextoEnvio) return@launch
                _uiState.update {
                    it.copy(
                        intento = intento,
                        explicacion = explicacion.orEmpty(),
                        mensaje = if (explicacion == null) "Tu respuesta está guardada. No pudimos cargar la explicación." else null,
                        reintentando = false,
                        respuestaSeleccionada = intento.respuestaElegida,
                        enviando = false
                    )
                }
                actualizarContinuacion()
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                if (contexto != contextoEnvio) return@launch
                _uiState.update {
                    it.copy(
                        enviando = false,
                        mensaje = "No se pudo guardar tu respuesta. Inténtalo nuevamente."
                    )
                }
            }
        }
    }
}
