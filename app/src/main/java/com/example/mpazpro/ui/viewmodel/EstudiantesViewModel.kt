package com.example.mpazpro.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.mpazpro.data.remote.SupabaseDirecto
import com.example.mpazpro.data.repository.AltaEstudianteSupabaseRepository
import com.example.mpazpro.data.repository.SesionDocenteRemota
import com.example.mpazpro.data.local.MpazDatabase
import com.example.mpazpro.data.media.FotoStorage
import com.example.mpazpro.data.repository.EstudianteRepository
import com.example.mpazpro.model.EstudiantesUiState
import com.example.mpazpro.validation.RutValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class EstudiantesViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val database = MpazDatabase.obtenerInstancia(application)

    private val repository = EstudianteRepository(
        estudianteDao = database.estudianteDao(),
        cursoDao = database.cursoDao(),
        actividadDao = database.actividadDao()
    )

    private val altaSupabase by lazy { AltaEstudianteSupabaseRepository(database, SupabaseDirecto.docente, SesionDocenteRemota.repository) }

    private val fotoStorage = FotoStorage(application)

    private val _uiState = MutableStateFlow(EstudiantesUiState())
    val uiState = _uiState.asStateFlow()

    private var contextoActual: Pair<Long, Long>? = null
    private var observacionJob: Job? = null

    fun cargar(cursoId: Long, docenteId: Long) {
        val nuevoContexto = cursoId to docenteId

        if (contextoActual == nuevoContexto) return

        observacionJob?.cancel()
        contextoActual = nuevoContexto
        _uiState.value = EstudiantesUiState()

        observacionJob = viewModelScope.launch {
            try {
                val curso = repository.obtenerCurso(cursoId, docenteId)

                if (curso == null) {
                    _uiState.update {
                        it.copy(
                            cargando = false,
                            mensaje = "El curso no está disponible."
                        )
                    }
                    return@launch
                }

                _uiState.update { it.copy(curso = curso) }

                combine(
                    repository.observarEstudiantes(cursoId, docenteId),
                    repository.observarRetirados(cursoId, docenteId),
                    database.altaEstudiantePendienteDao().observarCurso(cursoId)
                ) { estudiantes, retirados, altas -> Triple(estudiantes, retirados, altas) }
                    .collect { (estudiantes, retirados, altas) ->
                        _uiState.update { it.copy(estudiantes = estudiantes, retirados = retirados, altas = altas.associateBy { alta -> alta.estudianteId }, cargando = false) }
                    }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        cargando = false,
                        mensaje = "No se pudieron cargar los estudiantes."
                    )
                }
            }
        }
    }

    fun retirarEstudiantes(ids: Set<Long>, alTerminar: () -> Unit) {
        val actual = contextoActual ?: return
        val estado = _uiState.value
        if (estado.guardando || estado.importandoFoto || ids.isEmpty() ||
            !estado.estudiantes.map { it.id }.containsAll(ids)) return
        _uiState.update { it.copy(guardando = true, mensaje = null) }
        viewModelScope.launch {
            try {
                repository.retirarEstudiantes(ids.toList(), actual.first, actual.second)
                if (contextoActual == actual) {
                    _uiState.update { it.copy(mensaje = "Estudiantes retirados: ${ids.size}. Puedes restaurarlos cuando quieras.") }
                    alTerminar()
                }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                if (contextoActual == actual) _uiState.update { it.copy(mensaje = "No se pudieron retirar los estudiantes. Vuelve a intentarlo.") }
            } finally {
                if (contextoActual == actual) _uiState.update { it.copy(guardando = false) }
            }
        }
    }

    fun restaurarEstudiante(id: Long) {
        val actual = contextoActual ?: return
        val estado = _uiState.value
        if (estado.guardando || estado.importandoFoto || estado.retirados.none { it.id == id }) return
        _uiState.update { it.copy(guardando = true, mensaje = null) }
        viewModelScope.launch {
            try {
                repository.restaurarEstudiante(id, actual.first, actual.second)
                if (contextoActual == actual) _uiState.update { it.copy(mensaje = "Estudiante restaurado con su perfil y avances.") }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                if (contextoActual == actual) _uiState.update { it.copy(mensaje = "No se pudo restaurar al estudiante.") }
            } finally {
                if (contextoActual == actual) _uiState.update { it.copy(guardando = false) }
            }
        }
    }

    fun actualizarNombre(valor: String) {
        if (_uiState.value.guardando) return

        _uiState.update {
            it.copy(
                nombre = valor,
                errorNombre = null,
                mensaje = null
            )
        }
    }

    fun actualizarRut(valor: String) { _uiState.update { it.copy(rut = valor.take(12), errorAcceso = null) } }
    fun actualizarPin(valor: String) { _uiState.update { it.copy(pin = valor.filter(Char::isDigit).take(4), errorAcceso = null) } }

    fun editarAcceso(id: Long) {
        val estudiante = _uiState.value.estudiantes.find { it.id == id } ?: return
        if (id in _uiState.value.altas) {
            _uiState.update { it.copy(mensaje = "No se puede cambiar el acceso mientras exista un alta remota pendiente o confirmada.") }
            return
        }
        _uiState.update { it.copy(editandoAccesoId = id, rut = estudiante.rut.orEmpty(), pin = "", errorAcceso = null) }
    }

    fun cancelarAcceso() { _uiState.update { it.copy(editandoAccesoId = null, rut = "", pin = "", errorAcceso = null) } }

    fun guardarAcceso() {
        val actual = _uiState.value
        val id = actual.editandoAccesoId ?: return
        val curso = actual.curso ?: return
        val docenteId = contextoActual?.second ?: return
        if (actual.guardando) return
        if (RutValidator.normalizar(actual.rut) == null || !RutValidator.pinValido(actual.pin)) {
            _uiState.update { it.copy(errorAcceso = "Ingresa un RUT válido y un PIN de 4 números.") }
            return
        }
        _uiState.update { it.copy(guardando = true) }
        viewModelScope.launch {
            try {
                check(database.altaEstudiantePendienteDao().buscar(id) == null) {
                    "El acceso ya tiene un alta remota"
                }
                repository.configurarAcceso(id, curso.id, docenteId, actual.rut, actual.pin)
                _uiState.update { it.copy(guardando = false, editandoAccesoId = null, rut = "", pin = "", mensaje = "Acceso del estudiante actualizado.") }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                _uiState.update { it.copy(guardando = false, errorAcceso = "No se pudo guardar. Revisa el RUT; si existe un alta remota, no cambies el acceso desde aquí.") }
            }
        }
    }

    /** Alta remota explícita para la demostración; nunca modifica el acceso local. */
    fun registrarEnServidor(id: Long, pin: String, alTerminar: () -> Unit) {
        val contexto = contextoActual ?: return
        val estudiante = _uiState.value.estudiantes.find { it.id == id } ?: return
        if (_uiState.value.guardando || (!SupabaseDirecto.configurado && !com.example.mpazpro.BuildConfig.DEBUG)) return
        if (!RutValidator.pinValido(pin) || estudiante.rut == null || estudiante.pinHash == null ||
            estudiante.pinSalt == null || estudiante.pinIteraciones == null) {
            _uiState.update { it.copy(mensaje = "Configura primero el RUT y PIN del estudiante.") }
            return
        }
        _uiState.update { it.copy(guardando = true, mensaje = null) }
        viewModelScope.launch {
            try {
                val coincide = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.example.mpazpro.security.PasswordHasher.verificar(pin, estudiante.pinHash, estudiante.pinSalt, estudiante.pinIteraciones)
                }
                check(coincide) { "PIN incorrecto" }
                if (SupabaseDirecto.configurado) {
                    altaSupabase.preparar(estudiante.id)
                    altaSupabase.enviar(estudiante, contexto.second, pin)
                    if (contextoActual == contexto) {
                        _uiState.update { it.copy(mensaje = "Estudiante confirmado en Supabase.") }
                        alTerminar()
                    }
                    return@launch
                }
                requireNotNull(database.cursoDao().buscarPorIdYDocente(contexto.first, contexto.second))
                val vinculo = requireNotNull(database.vinculoCursoDao().buscar(contexto.first))
                val identidad = com.example.mpazpro.data.remote.ServicioActividadesServidor.api.identidadCatalogo()
                check(identidad.persistente && identidad.identificador == vinculo.catalogoId)
                com.example.mpazpro.data.repository.SesionDocenteRemota.repository.registrarEstudiante(vinculo.cursoServidorId, estudiante.rut, pin)
                if (contextoActual == contexto) {
                    _uiState.update { it.copy(mensaje = "Estudiante habilitado en el servidor de prueba.") }
                    alTerminar()
                }
            } catch (e: CancellationException) { throw e }
            catch (e: com.example.mpazpro.data.repository.OperacionDocenteRechazada) {
                if (contextoActual == contexto) _uiState.update { it.copy(mensaje = if (e.codigo == 409)
                    "El RUT ya existe en el servidor. No se modificó su acceso."
                    else "No se pudo habilitar en el servidor; revisa sesión, curso y conexión.") }
            } catch (_: Exception) {
                if (contextoActual == contexto) _uiState.update { it.copy(mensaje = if (SupabaseDirecto.configurado) "No se confirmó el envío. Sigue pendiente: revisa el PIN, la sesión, el curso y la conexión; reintenta con el mismo PIN." else "No se pudo habilitar. Revisa el PIN, la sesión, la vinculación y la conexión.") }
            } finally {
                if (contextoActual == contexto) _uiState.update { it.copy(guardando = false) }
            }
        }
    }

    fun seleccionarFoto(uri: Uri) {
        val actual = _uiState.value
        if (actual.guardando || actual.importandoFoto) return

        _uiState.update {
            it.copy(
                importandoFoto = true,
                errorFoto = null,
                mensaje = null
            )
        }

        viewModelScope.launch {
            try {
                val ruta = fotoStorage.importar(uri)

                _uiState.update {
                    it.copy(
                        fotoRuta = ruta,
                        importandoFoto = false,
                        errorFoto = null
                    )
                }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        importandoFoto = false,
                        errorFoto =
                            "No se pudo cargar la foto. Usa una imagen de hasta 10 MB."
                    )
                }
            }
        }
    }

    fun mostrarErrorFoto(mensaje: String) {
        _uiState.update { it.copy(errorFoto = mensaje) }
    }

    fun registrar() {
        val actual = _uiState.value
        val curso = actual.curso ?: return
        val docenteId = contextoActual?.second ?: return

        if (
            actual.guardando ||
            actual.cargando ||
            actual.importandoFoto
        ) return

        val nombreLimpio = actual.nombre
            .trim()
            .replace(Regex("\\s+"), " ")

        val errorNombre = when {
            nombreLimpio.isBlank() -> "Ingresa el nombre"
            nombreLimpio.length < 2 -> "Escribe al menos 2 caracteres"
            else -> null
        }

        val foto = actual.fotoRuta

        _uiState.update {
            it.copy(
                errorNombre = errorNombre,
                errorFoto = null,
                mensaje = null
            )
        }

        if (RutValidator.normalizar(actual.rut) == null || !RutValidator.pinValido(actual.pin)) {
            _uiState.update { it.copy(errorAcceso = "Ingresa un RUT válido y un PIN de 4 números.") }
            return
        }
        if (errorNombre != null) return

        _uiState.update { it.copy(guardando = true) }

        viewModelScope.launch {
            try {
                val estudianteId = database.withTransaction {
                    val id = repository.registrar(
                        cursoId = curso.id,
                        docenteId = docenteId,
                        nombre = nombreLimpio,
                        fotoRuta = foto,
                        rut = actual.rut,
                        pin = actual.pin
                    )
                    if (SupabaseDirecto.configurado) altaSupabase.preparar(id)
                    id
                }

                _uiState.update {
                    it.copy(
                        nombre = "",
                        rut = "",
                        pin = "",
                        errorAcceso = null,
                        fotoRuta = null,
                        errorFoto = null,
                        mensaje = if (SupabaseDirecto.configurado) "Guardado localmente; envío pendiente." else "Estudiante guardado en este dispositivo."
                    )
                }
                if (SupabaseDirecto.configurado) {
                    try {
                        val estudiante = requireNotNull(database.estudianteDao().buscarPorRut(requireNotNull(RutValidator.normalizar(actual.rut))))
                        check(estudiante.id == estudianteId)
                        altaSupabase.enviar(estudiante, docenteId, actual.pin)
                        _uiState.update { it.copy(mensaje = "Estudiante guardado localmente y confirmado en Supabase.") }
                    } catch (cancelacion: CancellationException) {
                        throw cancelacion
                    } catch (_: Exception) {
                        _uiState.update { it.copy(mensaje = "Estudiante guardado localmente. Envío pendiente: vuelve a intentarlo con el mismo PIN.") }
                    }
                }
                _uiState.update { it.copy(guardando = false) }
            } catch (cancelacion: CancellationException) {
                throw cancelacion
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        guardando = false,
                        mensaje = "No se pudo guardar. Revisa que el RUT no esté registrado."
                    )
                }
            }
        }
    }
}
