package com.example.mpazpro.data.remote

import java.io.IOException
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

/** Adaptador del contrato docente actual. Nunca vuelve a Spring tras un fallo de Supabase. */
internal class ApiDocenteSupabase(private val cliente: ClienteSupabase) : DocenteAutenticadoApi {
    override suspend fun registrar(datos: CredencialesDocenteRemoto) = respuesta {
        cliente.registrar(datos.correo,datos.clave,datos.nombre)
        perfil()
    }
    override suspend fun entrar(datos: CredencialesDocenteRemoto) = respuesta {
        cliente.entrar(datos.correo,datos.clave)
        perfil()
    }
    override suspend fun sesion() = respuesta { perfil() }
    private suspend fun perfil(): PerfilDocenteRemoto {
        val usuario=cliente.usuarioActual()
        val perfil=cliente.rpc.perfil(cliente.bearer(),mapOf("p_nombre" to usuario.user_metadata?.nombre))
        check(perfil.usuario==usuario.id && perfil.id>0) { "Identidad de Supabase inválida" }
        check(cliente.usuarioActual().id==usuario.id) { "La sesión cambió" }
        return perfil
    }
    override suspend fun salir() = respuesta { cliente.salir(); Unit }
    override suspend fun cursos() = respuesta { cliente.rpc.cursos(cliente.bearer()) }
    override suspend fun crearCurso(clave: String, datos: CrearCursoDocenteRemoto) = respuesta {
        cliente.rpc.crearCurso(cliente.bearer(),mapOf("p_seccion" to datos.seccion,"p_operacion" to clave))
    }
    override suspend fun publicar(cursoId: Long, clave: String, actividad: SolicitudPublicacion) = respuesta {
        require(cursoId == actividad.cursoId)
        cliente.rpc.publicar(cliente.bearer(),PublicacionSupabase(cursoId,clave,actividad))
    }
    override suspend fun registrarEstudiante(cursoId: Long, datos: RegistroEstudianteRemoto): Response<Unit> {
        // El contrato antiguo no tiene nombre ni operación durable. No inventar un alumno.
        throw IOException("El alta directa necesita nombre y clave de operación; usa el repositorio Supabase")
    }
    override suspend fun retirar(cursoId: Long, claves: List<String>) = respuesta {
        // Cada retiro es idempotente. Si falla uno, el llamador conserva el pendiente.
        for (clave in claves) {
            val r = cliente.rpc.visibilidad(cliente.bearer(),VisibilidadSupabase(cursoId,clave,false,true))
            if (!r.isSuccessful) throw HttpException(r)
        }
        Unit
    }
    override suspend fun estadoPublicacion(cursoId: Long, clave: String) = respuesta {
        cliente.rpc.estadoPublicacion(cliente.bearer(),ClavePublicacionSupabase(cursoId,clave))
            ?: EstadoClavePublicacion(publicada=false,retirada=false)
    }
    override suspend fun actividades(cursoId: Long, asignaturaId: String) = respuesta {
        cliente.rpc.actividades(cliente.bearer(),CursoAsignaturaSupabase(cursoId,asignaturaId))
    }
    override suspend fun resultados(cursoId: Long, actividadId: Long) = respuesta {
        val resultados = cliente.rpc.resultados(cliente.bearer(),mapOf("p_curso" to cursoId))
        val ultimos = resultados.mapNotNull { alumno ->
            alumno.historial.filter { it.actividadId == actividadId }.maxByOrNull { it.numero }
        }
        ResultadoAgregadoRemoto(actividadId,ultimos.count { it.finalizada }.toLong(),ultimos.count { it.correcta }.toLong())
    }
    private suspend fun <T> respuesta(accion: suspend () -> T): Response<T> = try {
        Response.success(accion())
    } catch (e: CancellationException) { throw e }
      catch (e: HttpException) {
        if (e.code() == 401) cliente.limpiar()
        // Los cuerpos del servicio pueden contener datos; no propagar sus detalles a la UI.
        Response.error(e.code(),"{}".toResponseBody("application/json".toMediaType()))
    }
}

internal class CatalogoSupabase(private val cliente: ClienteSupabase) : ActividadesServidorApi {
    override suspend fun identidadCatalogo() = cliente.rpc.catalogo()
    override suspend fun listarCursos() = cliente.rpc.cursos(cliente.bearer()).map { CursoCompartidoServidor(it.id,it.nombre) }
    override suspend fun crearSiguienteCurso(): CursoCompartidoServidor =
        throw IOException("Elige una sección y conserva la clave de operación antes de crear el curso")
    override suspend fun listar(): List<ActividadServidor> =
        throw IOException("Consulta las actividades mediante el curso autorizado")
}
