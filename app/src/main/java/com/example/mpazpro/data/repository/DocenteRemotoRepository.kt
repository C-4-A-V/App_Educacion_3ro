package com.example.mpazpro.data.repository

import com.example.mpazpro.data.remote.*
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Response

object SesionDocenteRemota {
    val repository: DocenteRemotoRepository by lazy {
        if (SupabaseDirecto.configurado) {
            DocenteRemotoRepository(ApiDocenteSupabase(SupabaseDirecto.docente), SupabaseDirecto.docente::limpiar)
        } else {
            DocenteRemotoRepository(ClienteDocenteAutenticado(com.example.mpazpro.BuildConfig.URL_SERVIDOR))
        }
    }
}

class SesionDocenteExpirada : IOException("La sesión del servidor terminó")
class OperacionDocenteRechazada(val codigo: Int) : IOException("El servidor rechazó la operación: $codigo")

/** Acceso remoto explícito e independiente del perfil guardado en Room. */
class DocenteRemotoRepository(
    private val api: DocenteAutenticadoApi,
    private val limpiarSesion: () -> Unit
) {
    constructor(cliente: ClienteDocenteAutenticado) : this(cliente.api, cliente::limpiarSesion)
    private val mutex = Mutex()
    private val _sesion = MutableStateFlow<PerfilDocenteRemoto?>(null)
    val sesion = _sesion.asStateFlow()

    suspend fun registrar(correo: String, clave: String, nombre: String? = null): PerfilDocenteRemoto =
        mutex.withLock { obtener(api.registrar(CredencialesDocenteRemoto(correo.trim(), clave, nombre))) }

    suspend fun entrar(correo: String, clave: String): PerfilDocenteRemoto = mutex.withLock {
        limpiarSesion()
        _sesion.value = null
        val perfil = obtener(api.entrar(CredencialesDocenteRemoto(correo.trim(), clave)))
        check(perfil.id > 0) { "Identidad de servidor inválida" }
        _sesion.value = perfil
        perfil
    }

    suspend fun recuperarSesion(): PerfilDocenteRemoto = mutex.withLock {
        val perfil = obtener(api.sesion())
        check(perfil.id > 0) { "Identidad de servidor inválida" }
        _sesion.value = perfil
        perfil
    }

    suspend fun salir() = mutex.withLock {
        _sesion.value = null
        try { api.salir() }
        finally { limpiarSesion() }
    }

    suspend fun cursos(): List<CursoDocenteRemoto> = mutex.withLock {
        exigirSesion()
        obtener(api.cursos()).also { cursos ->
            check(cursos.all { it.id > 0 } && cursos.map { it.id }.distinct().size == cursos.size)
        }
    }

    /** La clave debe persistirse antes del envío y reutilizarse para reintentar la misma operación. */
    suspend fun crearCurso(seccion: String, clave: String): CursoDocenteRemoto = mutex.withLock {
        exigirSesion()
        require(seccion.matches(Regex("[A-Z]")))
        require(UUID.fromString(clave).toString() == clave)
        obtener(api.crearCurso(clave, CrearCursoDocenteRemoto(seccion)))
    }

    suspend fun publicar(cursoId: Long, clave: String, actividad: SolicitudPublicacion): RespuestaPublicacion =
        mutex.withLock {
            exigirSesion()
            require(cursoId > 0 && actividad.cursoId == cursoId && UUID.fromString(clave).toString() == clave)
            obtener(api.publicar(cursoId, clave, actividad)).also {
                check(it.actividadId != null && it.actividadId > 0)
            }
        }

    suspend fun registrarEstudiante(cursoId: Long, rut: String, pin: String) = mutex.withLock {
        exigirSesion()
        require(cursoId > 0 && rut.matches(Regex("[0-9]{7,8}-[0-9K]")) && pin.matches(Regex("[0-9]{4}")))
        verificarSinCuerpo(api.registrarEstudiante(cursoId, RegistroEstudianteRemoto(rut, pin)))
    }

    suspend fun retirar(cursoId: Long, claves: List<String>) = mutex.withLock {
        exigirSesion()
        require(cursoId > 0 && claves.isNotEmpty())
        verificarSinCuerpo(api.retirar(cursoId, claves))
    }

    private fun verificarSinCuerpo(respuesta: Response<Unit>) {
        if (respuesta.code() == 401) {
            limpiarSesion()
            _sesion.value = null
            throw SesionDocenteExpirada()
        }
        if (!respuesta.isSuccessful) throw OperacionDocenteRechazada(respuesta.code())
    }

    suspend fun estadoPublicacion(cursoId: Long, clave: String): EstadoClavePublicacion = mutex.withLock {
        exigirSesion()
        require(cursoId > 0 && UUID.fromString(clave).toString() == clave)
        obtener(api.estadoPublicacion(cursoId, clave))
    }

    suspend fun actividades(cursoId: Long, asignaturaId: String): List<ActividadRemotaEstudiante> = mutex.withLock {
        exigirSesion()
        require(cursoId > 0)
        obtener(api.actividades(cursoId, asignaturaId))
    }

    suspend fun resultados(cursoId: Long, actividadId: Long): ResultadoAgregadoRemoto = mutex.withLock {
        exigirSesion()
        require(cursoId > 0 && actividadId > 0)
        obtener(api.resultados(cursoId, actividadId)).also {
            check(it.actividadId == actividadId && it.correctas in 0..it.finalizadas)
        }
    }

    private fun exigirSesion() {
        if (_sesion.value == null) throw SesionDocenteExpirada()
    }

    private fun <T> obtener(respuesta: Response<T>): T {
        if (respuesta.code() == 401) {
            limpiarSesion()
            _sesion.value = null
            throw SesionDocenteExpirada()
        }
        if (!respuesta.isSuccessful) throw OperacionDocenteRechazada(respuesta.code())
        return requireNotNull(respuesta.body()) { "Respuesta vacía del servidor" }
    }
}
