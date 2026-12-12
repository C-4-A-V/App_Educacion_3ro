package com.example.mpazpro.data.repository

import androidx.room.withTransaction
import com.example.mpazpro.data.local.AltaEstudiantePendiente
import com.example.mpazpro.data.local.EstudianteEntity
import com.example.mpazpro.data.local.MpazDatabase
import com.example.mpazpro.data.remote.AltaEstudianteSupabase
import com.example.mpazpro.data.remote.ClienteSupabase
import com.example.mpazpro.validation.RutValidator
import java.util.UUID

/** El PIN solo vive durante la llamada; la operación se guarda antes de enviar. */
internal class AltaEstudianteSupabaseRepository(
    private val base: MpazDatabase,
    private val cliente: ClienteSupabase,
    private val docentes: DocenteRemotoRepository
) {
    suspend fun preparar(estudianteId: Long) {
        base.altaEstudiantePendienteDao().insertar(
            AltaEstudiantePendiente(estudianteId, UUID.randomUUID().toString())
        )
    }

    suspend fun enviar(estudiante: EstudianteEntity, docenteLocalId: Long, pin: String) {
        val usuario = cliente.usuarioActual()
        check(!usuario.is_anonymous)
        val perfil = docentes.recuperarSesion()
        val catalogo = cliente.rpc.catalogo()
        check(catalogo.persistente)
        val catalogoId = requireNotNull(catalogo.identificador)
        check(UUID.fromString(catalogoId).toString() == catalogoId)
        val identidad = base.identidadSupabaseDao().buscar(catalogoId, usuario.id)
        check(identidad?.docenteLocalId == docenteLocalId && identidad.docenteServidorId == perfil.id)
        check(base.cursoDao().buscarPorIdYDocente(estudiante.cursoId, docenteLocalId) != null)
        val vinculo = requireNotNull(base.cursoAutenticadoDao().buscarPorLocal(estudiante.cursoId))
        check(vinculo.catalogoId == catalogoId && vinculo.docenteServidorId == perfil.id)
        val dao = base.altaEstudiantePendienteDao()
        val alta = base.withTransaction {
            preparar(estudiante.id)
            val actual = requireNotNull(dao.buscar(estudiante.id))
            if (actual.catalogoId == null) {
                check(dao.vincular(estudiante.id, catalogoId, usuario.id, vinculo.cursoServidorId) == 1)
            }
            requireNotNull(dao.buscar(estudiante.id)).also {
                check(it.catalogoId == catalogoId && it.usuarioUuid == usuario.id &&
                    it.cursoServidorId == vinculo.cursoServidorId)
            }
        }
        if (alta.estudianteServidorId != null) return
        check(cliente.usuarioActual().id == usuario.id)
        val rut = requireNotNull(estudiante.rut)
        val resultado = cliente.rpc.guardarEstudiante(cliente.bearer(), AltaEstudianteSupabase(
            vinculo.cursoServidorId, alta.operacion, estudiante.nombre, rut, pin
        ))
        check(cliente.usuarioActual().id == usuario.id && docentes.sesion.value == perfil)
        check(UUID.fromString(resultado.id).toString() == resultado.id)
        check(resultado.cursoId == vinculo.cursoServidorId &&
            resultado.nombre == estudiante.nombre && RutValidator.normalizar(resultado.rut) == rut)
        check(dao.confirmar(estudiante.id, alta.operacion, catalogoId, usuario.id,
            vinculo.cursoServidorId, resultado.id) == 1)
    }
}
