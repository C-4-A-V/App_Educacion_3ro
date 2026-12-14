package com.example.mpazpro.data.repository

import androidx.room.withTransaction
import com.example.mpazpro.data.local.EnvioSupabaseEntity
import com.example.mpazpro.data.local.MpazDatabase
import com.example.mpazpro.data.remote.ClienteAlumnoSupabase
import com.example.mpazpro.data.remote.CuentaAlumnoSupabase
import com.example.mpazpro.data.remote.RespuestaSupabase
import com.example.mpazpro.data.remote.ResultadoRespuestaAula
import com.example.mpazpro.data.remote.validarRespuestaSupabase
import com.google.gson.Gson
import java.util.UUID

/** Outbox durable: PENDIENTE antes del HTTP, CONFIRMADO solo al comprobar el ACK.
 * Los errores de conexión y 409 conservan la orden y su respuesta original.
 * Consultar `pendientes` no suma progreso ni estrellas.
 */
class RespuestasSupabaseRepository(private val base: MpazDatabase, private val cliente: ClienteAlumnoSupabase) {
    private val json=Gson()
    private val dao=base.envioSupabaseDao()

    suspend fun responder(actividad: Long, numero: Int, respuesta: Int): ResultadoRespuestaAula {
        require(actividad>0 && numero in 1..3 && respuesta in 0..3)
        val cuenta=cliente.contexto()
        val orden=base.withTransaction {
            val anterior=dao.buscar(cuenta.catalogoId,cuenta.estudianteId,actividad,numero)
            if (anterior != null) {
                check(anterior.respuesta==respuesta) { "Confirma primero la respuesta que quedó pendiente" }
                anterior
            } else {
                EnvioSupabaseEntity(cuenta.catalogoId,cuenta.estudianteId,actividad,numero,respuesta,UUID.randomUUID().toString())
                    .also { check(dao.insertar(it)!=-1L) }
            }
        }
        return enviar(cuenta,orden)
    }
    suspend fun pendientes(): List<EnvioSupabaseEntity> {
        val cuenta=cliente.contexto()
        return dao.pendientes(cuenta.catalogoId,cuenta.estudianteId)
    }
    suspend fun reintentar(): Int {
        val cuenta=cliente.contexto()
        val ordenes=dao.pendientes(cuenta.catalogoId,cuenta.estudianteId)
        for (orden in ordenes) enviar(cuenta,orden)
        return ordenes.size
    }
    private suspend fun enviar(cuenta: CuentaAlumnoSupabase, orden: EnvioSupabaseEntity): ResultadoRespuestaAula {
        check(orden.catalogoId==cuenta.catalogoId && orden.estudianteId==cuenta.estudianteId)
        if (orden.confirmado) {
            return json.fromJson(requireNotNull(orden.resultadoJson),ResultadoRespuestaAula::class.java)
                .also { validar(orden,it) }
        }
        val resultado=cliente.responder(cuenta,RespuestaSupabase(orden.actividadId,orden.operacion,orden.numero,orden.respuesta))
        validar(orden,resultado)
        base.withTransaction {
            val cambio=dao.confirmar(cuenta.catalogoId,cuenta.estudianteId,orden.operacion,json.toJson(resultado))
            if (cambio==0) {
                val anterior=requireNotNull(dao.buscar(cuenta.catalogoId,cuenta.estudianteId,orden.actividadId,orden.numero))
                check(anterior.confirmado && json.fromJson(anterior.resultadoJson,ResultadoRespuestaAula::class.java)==resultado)
            }
        }
        return resultado
    }
    private fun validar(orden: EnvioSupabaseEntity, resultado: ResultadoRespuestaAula) {
        validarRespuestaSupabase(resultado)
        check(resultado.numero==orden.numero && resultado.respuestaElegida==orden.respuesta)
    }
}
