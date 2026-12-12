package com.example.mpazpro.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mpazpro.BuildConfig
import com.example.mpazpro.data.local.IntentoActividadEntity
import com.example.mpazpro.data.remote.ActividadRemotaEstudiante
import com.example.mpazpro.data.remote.ClienteAulaEnLinea
import com.example.mpazpro.data.remote.CodigoAlumno
import com.example.mpazpro.data.remote.RespuestaAlumnoEnLinea
import com.example.mpazpro.data.remote.ResultadoRespuestaAula
import com.example.mpazpro.model.ActividadParaResolver
import com.example.mpazpro.model.Asignatura
import com.example.mpazpro.model.ResolverActividadUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class AulaEnLineaUiState(
    val conectada: Boolean = false,
    val ocupada: Boolean = false,
    val asignatura: Asignatura? = null,
    val actividades: List<ActividadRemotaEstudiante> = emptyList(),
    val detalle: ResolverActividadUiState? = null,
    val mensaje: String? = null
)

class AulaEnLineaViewModel : ViewModel() {
    private val cliente = ClienteAulaEnLinea(BuildConfig.URL_SERVIDOR)
    private val actual = MutableStateFlow(AulaEnLineaUiState())
    val estado = actual.asStateFlow()

    fun entrar(codigo: String) = operar {
        cliente.api.entrar(CodigoAlumno(codigo.trim().lowercase()))
        actual.update { it.copy(conectada = true) }
    }

    fun consultar(asignatura: Asignatura) = operar {
        actual.update { it.copy(asignatura = asignatura, actividades = emptyList(), detalle = null) }
        val lista = cliente.api.actividades(asignatura.id)
        actual.update { it.copy(actividades = lista) }
    }

    fun abrir(id: Long) = operar { cargarDetalle(id) }

    private suspend fun cargarDetalle(id: Long) {
        val remota = cliente.api.actividad(id)
        val respuesta = cliente.api.estado(id)
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        val resultado = respuesta.body()
        val actividad = ActividadParaResolver(
            remota.id, remota.asignaturaId, remota.titulo, remota.instrucciones, remota.pregunta,
            remota.alternativaA, remota.alternativaB, remota.alternativaC, remota.alternativaD,
            remota.maxIntentos, remota.pista
        )
        actual.update {
            it.copy(detalle = ResolverActividadUiState(actividad = actividad, cargando = false)
                .conResultado(resultado, id))
        }
    }

    fun cerrarPregunta() {
        if (!actual.value.ocupada) actual.update { it.copy(detalle = null, mensaje = null) }
    }

    fun seleccionar(indice: Int) {
        val detalle = actual.value.detalle ?: return
        if (actual.value.ocupada || detalle.seleccionBloqueada || indice !in 0..3) return
        if (detalle.intento != null && !detalle.reintentando) return
        actual.update { it.copy(detalle = detalle.copy(respuestaSeleccionada = indice, mensaje = null)) }
    }

    fun reintentar() {
        val detalle = actual.value.detalle ?: return
        if (actual.value.ocupada || detalle.intento?.finalizada != false) return
        actual.update { it.copy(detalle = detalle.copy(reintentando = true, respuestaSeleccionada = -1)) }
    }

    fun enviar() {
        val detalle = actual.value.detalle ?: return
        val id = detalle.actividad?.id ?: return
        if (detalle.respuestaSeleccionada !in 0..3 || (detalle.intento != null && !detalle.reintentando)) return
        operar {
            try {
                val resultado = cliente.api.responder(RespuestaAlumnoEnLinea(
                    id, (detalle.intento?.numero ?: 0) + 1, detalle.respuestaSeleccionada
                ))
                actual.update { it.copy(detalle = detalle.conResultado(resultado, id)) }
            } catch (error: HttpException) {
                if (error.code() != 409) throw error
                cargarDetalle(id)
                actual.update {
                    it.copy(detalle = it.detalle?.copy(mensaje = "El intento cambió en otro teléfono. Cargamos la última respuesta."))
                }
            } catch (error: java.io.IOException) {
                actual.update { it.copy(detalle = detalle.copy(seleccionBloqueada = true)) }
                throw error
            }
        }
    }

    fun salir() {
        if (actual.value.ocupada) return
        val conectada = actual.value.conectada
        actual.value = AulaEnLineaUiState(ocupada = conectada)
        if (!conectada) return
        viewModelScope.launch {
            try {
                cliente.api.salir()
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                // La cookie local se elimina incluso si no se pudo cerrar la sesión en el servidor.
            } finally {
                cliente.limpiarSesion()
                actual.value = AulaEnLineaUiState()
            }
        }
    }

    private fun operar(accion: suspend () -> Unit) {
        if (actual.value.ocupada) return
        actual.update { it.copy(ocupada = true, mensaje = null) }
        viewModelScope.launch {
            try {
                accion()
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (error: Exception) {
                if (error is HttpException && error.code() == 401) {
                    cliente.limpiarSesion()
                    actual.value = AulaEnLineaUiState(mensaje = "El código es inválido o la sesión terminó.")
                } else {
                    val mensaje = "No se pudo confirmar la operación. Comprueba la conexión e inténtalo otra vez."
                    actual.update {
                        if (it.detalle == null) it.copy(mensaje = mensaje)
                        else it.copy(detalle = it.detalle.copy(mensaje = mensaje))
                    }
                }
            } finally {
                actual.update { it.copy(ocupada = false) }
            }
        }
    }

    private fun ResolverActividadUiState.conResultado(resultado: ResultadoRespuestaAula?, id: Long) =
        copy(
            intento = resultado?.let {
                IntentoActividadEntity(estudianteId = 0, actividadId = id, respuestaElegida = it.respuestaElegida,
                    respuestaCorrecta = it.respuestaCorrecta ?: -1, correcta = it.correcta,
                    numero = it.numero, finalizada = it.finalizada)
            },
            respuestaSeleccionada = resultado?.respuestaElegida ?: -1,
            explicacion = resultado?.explicacion.orEmpty(),
            seleccionBloqueada = false,
            reintentando = false,
            mensaje = null
        )

    override fun onCleared() { cliente.limpiarSesion() }
}
