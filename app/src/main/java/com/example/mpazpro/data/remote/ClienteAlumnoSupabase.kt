package com.example.mpazpro.data.remote

import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.mpazpro.model.ProgresoEstudiante
import com.example.mpazpro.validation.RutValidator

internal class AccesoAlumnoSupabase(val p_rut: String, val p_pin: String) {
    override fun toString() = "AccesoAlumnoSupabase([oculto])"
}
internal class IngresoAlumnoSupabase(val autenticado: Boolean, val estudianteId: String?, val cursoId: Long?, val nombre: String?) {
    override fun toString() = "IngresoAlumnoSupabase([oculto])"
}
internal data class RespuestaSupabase(val p_actividad: Long, val p_operacion: String, val p_numero: Int, val p_respuesta: Int)
/** Solo se construye después de un ingreso confirmado por el RPC autorizado. */
class CuentaAlumnoSupabase internal constructor(val catalogoId: String, val estudianteId: String, val cursoId: Long, val nombre: String) {
    override fun toString() = "CuentaAlumnoSupabase([oculto])"
}

/** Sesión separada en memoria del token docente. No confía en un curso/UUID enviado por la UI. */
class ClienteAlumnoSupabase internal constructor(private val cliente: ClienteSupabase) {
    private val mutex = Mutex()
    private var cuenta: CuentaAlumnoSupabase? = null

    suspend fun entrar(rut: String, pin: String): CuentaAlumnoSupabase = mutex.withLock {
        cuenta=null
        val normalizado = RutValidator.normalizar(rut)
            ?: throw IllegalArgumentException("Revisa tu RUT y PIN")
        require(RutValidator.pinValido(pin))
        cliente.prepararAnonimo()
        val resultado = cliente.rpc.ingresoEstudiante(cliente.bearer(),AccesoAlumnoSupabase(normalizado,pin))
        if (!resultado.autenticado) throw IOException("Revisa tu acceso o espera antes de reintentar")
        val catalogo = cliente.rpc.catalogo()
        check(catalogo.persistente)
        val id = requireNotNull(resultado.estudianteId)
        require(UUID.fromString(id).toString() == id && requireNotNull(resultado.cursoId)>0)
        val catalogoId = requireNotNull(catalogo.identificador)
        require(UUID.fromString(catalogoId).toString() == catalogoId)
        CuentaAlumnoSupabase(catalogoId,id,resultado.cursoId,requireNotNull(resultado.nombre)).also { cuenta=it }
    }
    suspend fun contexto(): CuentaAlumnoSupabase = mutex.withLock { requireNotNull(cuenta) { "Inicia sesión para sincronizar" } }
    private fun comprobar(esperada: CuentaAlumnoSupabase) { check(cuenta === esperada) { "La sesión cambió" } }
    suspend fun actividades(esperada: CuentaAlumnoSupabase, asignatura: String?): List<ActividadRemotaEstudiante> = mutex.withLock {
        comprobar(esperada)
        cliente.rpc.actividadesEstudiante(cliente.bearer(),mapOf("p_asignatura" to asignatura))
    }
    suspend fun progreso(esperada: CuentaAlumnoSupabase, asignatura: String? = null): ProgresoEstudiante = mutex.withLock {
        comprobar(esperada)
        cliente.rpc.progreso(cliente.bearer(),mapOf("p_asignatura" to asignatura)).also {
            check(it.total>=0 && it.completadas in 0..it.total && it.correctas in 0..it.completadas)
        }
    }
    suspend fun estado(esperada: CuentaAlumnoSupabase, actividad: Long): ResultadoRespuestaAula? = mutex.withLock {
        comprobar(esperada)
        cliente.rpc.estadoRespuesta(cliente.bearer(),mapOf("p_actividad" to actividad))?.also(::validarRespuestaSupabase)
    }
    internal suspend fun responder(esperada: CuentaAlumnoSupabase, datos: RespuestaSupabase): ResultadoRespuestaAula = mutex.withLock {
        comprobar(esperada)
        cliente.rpc.responder(cliente.bearer(),datos).also(::validarRespuestaSupabase)
    }
    suspend fun salir() = mutex.withLock {
        cuenta=null
        try {
            val respuesta = cliente.rpc.salidaEstudiante(cliente.bearer())
            if (!respuesta.isSuccessful) throw retrofit2.HttpException(respuesta)
        } finally {
            cliente.limpiar()
        }
    }
}

internal fun validarRespuestaSupabase(resultado: ResultadoRespuestaAula) {
    check(resultado.numero in 1..3 && resultado.respuestaElegida in 0..3)
    check(!resultado.correcta || resultado.finalizada)
    if (resultado.finalizada) {
        check(resultado.respuestaCorrecta in 0..3 && !resultado.explicacion.isNullOrBlank())
        check(resultado.correcta == (resultado.respuestaElegida == resultado.respuestaCorrecta))
    } else check(resultado.respuestaCorrecta == null && resultado.explicacion == null)
}
