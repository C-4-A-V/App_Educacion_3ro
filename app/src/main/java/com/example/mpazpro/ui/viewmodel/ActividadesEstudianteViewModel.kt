package com.example.mpazpro.ui.viewmodel

import android.app.Application
import com.example.mpazpro.BuildConfig
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mpazpro.data.local.MpazDatabase
import com.example.mpazpro.data.repository.ActividadEstudianteRepository
import com.example.mpazpro.data.remote.SesionAulaEstudiante
import com.example.mpazpro.model.ActividadesEstudianteUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ActividadesEstudianteViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val database = MpazDatabase.obtenerInstancia(application)
    private val repository = ActividadEstudianteRepository(database, soloVisibles = true)

    private val _uiState = MutableStateFlow(
        ActividadesEstudianteUiState()
    )

    val uiState = _uiState.asStateFlow()

    private var contexto: Pair<Long, String>? = null
    private var observacionJob: Job? = null
    private var consultaAulaJob: Job? = null

    fun cargar(
        estudianteId: Long,
        asignaturaId: String
    ) {
        val nuevoContexto = estudianteId to asignaturaId

        if (contexto == nuevoContexto) return

        observacionJob?.cancel()
        consultaAulaJob?.cancel()
        contexto = nuevoContexto
        _uiState.value = ActividadesEstudianteUiState()
        actualizarCompartidas()

        observacionJob = viewModelScope.launch {
            try {
                launch {
                    repository.observarActividades(estudianteId, asignaturaId).collect { visibles ->
                        _uiState.update { it.copy(actividades = visibles, cargando = false, mensaje = null) }
                    }
                }

                launch {
                    repository.observarProgresoAsignatura(
                        estudianteId = estudianteId,
                        asignaturaId = asignaturaId
                    ).collect { progreso ->
                        _uiState.update {
                            it.copy(progreso = progreso)
                        }
                    }
                }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        cargando = false,
                        mensaje = "No se pudieron cargar las actividades."
                    )
                }
            }
        }
    }

    fun actualizarCompartidasAutomaticamente() {
        if (consultaAulaJob?.isActive != true) actualizarCompartidas()
    }

    fun actualizarCompartidas() {
        val consulta = contexto ?: return
        if (!BuildConfig.DEBUG || !SesionAulaEstudiante.estaAutenticada(consulta.first)) return
        consultaAulaJob?.cancel()
        _uiState.update { it.copy(cargandoCompartidas = true, errorCompartidas = false) }
        consultaAulaJob = viewModelScope.launch {
            try {
                val lista = SesionAulaEstudiante.listar(consulta.first, consulta.second)
                val progreso = SesionAulaEstudiante.progreso(consulta.first, consulta.second)
                if (contexto == consulta) _uiState.update {
                    it.copy(actividadesCompartidas = lista, progresoCompartido = progreso, cargandoCompartidas = false)
                }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                if (contexto == consulta) _uiState.update {
                    it.copy(cargandoCompartidas = false, errorCompartidas = true, actividadesCompartidas = emptyList(), progresoCompartido = null)
                }
            }
        }
    }
}
