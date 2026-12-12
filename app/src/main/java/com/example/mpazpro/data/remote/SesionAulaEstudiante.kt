package com.example.mpazpro.data.remote

import com.example.mpazpro.BuildConfig
import com.example.mpazpro.data.repository.IntentoAulaPendiente
import com.example.mpazpro.data.repository.PreferenciasAulaEstudiante
import com.example.mpazpro.model.ProgresoEstudiante
import java.io.IOException
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

private data class CredencialesAula(val rut: String, val pin: String)
private data class EstadoAula(val autenticado: Boolean, val cursoId: Long)
private data class RespuestaAutenticada(val actividadId: Long, val numero: Int, val respuestaElegida: Int)

private interface ApiSesionAula {
    @POST("api/sesion-estudiante-prueba/login")
    suspend fun entrar(@Body credenciales: CredencialesAula): EstadoAula
    @POST("api/sesion-estudiante-prueba/logout")
    suspend fun salir()
    @GET("api/sesion-estudiante-prueba/actividades")
    suspend fun listar(@Query("asignaturaId") asignaturaId: String): List<ActividadRemotaEstudiante>
    @GET("api/sesion-estudiante-prueba/actividades/{id}")
    suspend fun obtener(@Path("id") id: Long): ActividadRemotaEstudiante
    @GET("api/sesion-estudiante-prueba/actividades/progreso")
    suspend fun progreso(@Query("asignaturaId") asignaturaId: String): ProgresoEstudiante
    @GET("api/sesion-estudiante-prueba/respuestas/{id}")
    suspend fun estado(@Path("id") id: Long): Response<ResultadoRespuestaAula>
    @POST("api/sesion-estudiante-prueba/respuestas")
    suspend fun responder(@Body respuesta: RespuestaAutenticada): ResultadoRespuestaAula
}

/** Sesión aislada de la sesión docente. Disponible solo en la variante de desarrollo. */
internal open class ClienteSesionAula(private val baseUrl: String) {
    private val cookies = object : CookieJar {
        private val valores = mutableListOf<Cookie>()
        @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            valores.removeAll { anterior -> anterior.expiresAt <= System.currentTimeMillis() ||
                cookies.any { it.name == anterior.name && it.domain == anterior.domain && it.path == anterior.path } }
            valores.addAll(cookies.filter { it.expiresAt > System.currentTimeMillis() })
        }
        @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> {
            valores.removeAll { it.expiresAt <= System.currentTimeMillis() }
            return valores.filter { it.matches(url) }
        }
        @Synchronized fun limpiar() = valores.clear()
    }
    private val api: ApiSesionAula by lazy {
        Retrofit.Builder().baseUrl(baseUrl)
            .client(OkHttpClient.Builder().cookieJar(cookies)
                .addInterceptor { cadena -> impedirSpringDuranteTransicion(); cadena.proceed(cadena.request()) }.build())
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiSesionAula::class.java)
    }
    @Volatile private var estudianteActual: Long? = null
    @Volatile private var catalogoActual: String? = null

    fun estaAutenticada(estudianteId: Long): Boolean =
        BuildConfig.DEBUG && estudianteActual == estudianteId && catalogoActual != null

    suspend fun entrar(estudianteId: Long, catalogoId: String, cursoServidorId: Long, rut: String, pin: String) {
        limpiar()
        check(BuildConfig.DEBUG) { "Aula autenticada no disponible" }
        val estado = api.entrar(CredencialesAula(rut, pin))
        if (!estado.autenticado || estado.cursoId != cursoServidorId) {
            try { api.salir() } finally { limpiar() }
            error("El curso de la sesión no corresponde al vínculo")
        }
        estudianteActual = estudianteId
        catalogoActual = catalogoId
    }

    fun limpiar() {
        estudianteActual = null
        catalogoActual = null
        cookies.limpiar()
    }

    private fun catalogo(estudianteId: Long): String {
        check(BuildConfig.DEBUG && estudianteActual == estudianteId) { "Inicia sesión de nuevo para acceder al aula" }
        return requireNotNull(catalogoActual)
    }

    suspend fun listar(estudianteId: Long, asignaturaId: String): List<ActividadRemotaEstudiante> {
        catalogo(estudianteId)
        return api.listar(asignaturaId)
    }

    suspend fun obtener(estudianteId: Long, id: Long): ActividadRemotaEstudiante {
        catalogo(estudianteId)
        return api.obtener(id)
    }

    suspend fun progreso(estudianteId: Long, asignaturaId: String): ProgresoEstudiante {
        catalogo(estudianteId)
        return api.progreso(asignaturaId).also {
            check(it.total >= 0 && it.completadas in 0..it.total && it.correctas in 0..it.completadas)
        }
    }

    suspend fun recuperar(estudianteId: Long, id: Long, prefs: PreferenciasAulaEstudiante): ResultadoRespuestaAula? {
        val catalogo = catalogo(estudianteId)
        val pendiente = prefs.pendiente(estudianteId, catalogo, id)
        if (pendiente != null) return enviar(estudianteId, id, pendiente, prefs)
        val respuesta = api.estado(id)
        if (respuesta.code() == 204) return null
        if (!respuesta.isSuccessful) throw IOException("No se pudo consultar el intento")
        return validar(requireNotNull(respuesta.body()))
    }

    suspend fun responder(estudianteId: Long, id: Long, numero: Int, respuesta: Int,
        prefs: PreferenciasAulaEstudiante): ResultadoRespuestaAula {
        val catalogo = catalogo(estudianteId)
        val pendiente = IntentoAulaPendiente(numero, respuesta)
        prefs.preparar(estudianteId, catalogo, id, pendiente)
        return enviar(estudianteId, id, pendiente, prefs)
    }

    private suspend fun enviar(estudianteId: Long, id: Long, pendiente: IntentoAulaPendiente,
        prefs: PreferenciasAulaEstudiante): ResultadoRespuestaAula {
        val catalogo = catalogo(estudianteId)
        val resultado = validar(api.responder(RespuestaAutenticada(id, pendiente.numero, pendiente.respuestaElegida)))
        check(resultado.numero == pendiente.numero && resultado.respuestaElegida == pendiente.respuestaElegida)
        prefs.confirmar(estudianteId, catalogo, id, pendiente)
        return resultado
    }

    suspend fun siguiente(estudianteId: Long, id: Long, asignaturaId: String,
        prefs: PreferenciasAulaEstudiante): Long? {
        val catalogo = catalogo(estudianteId)
        val lista = listar(estudianteId, asignaturaId)
        val indice = lista.indexOfFirst { it.id == id }
        val orden = if (indice < 0) lista else lista.drop(indice + 1) + lista.take(indice)
        for (actividad in orden) {
            if (actividad.id == id) continue
            if (prefs.pendiente(estudianteId, catalogo, actividad.id) != null) return actividad.id
            val estado = api.estado(actividad.id)
            if (estado.code() == 204) return actividad.id
            if (!estado.isSuccessful) throw IOException("No se pudo consultar la siguiente pregunta")
            if (!validar(requireNotNull(estado.body())).finalizada) return actividad.id
        }
        return null
    }

    private fun validar(resultado: ResultadoRespuestaAula): ResultadoRespuestaAula {
        check(resultado.numero in 1..3 && resultado.respuestaElegida in 0..3)
        check(!resultado.correcta || resultado.finalizada)
        if (resultado.finalizada) {
            check(resultado.respuestaCorrecta in 0..3)
            check(resultado.correcta == (resultado.respuestaElegida == resultado.respuestaCorrecta))
        } else check(resultado.respuestaCorrecta == null && resultado.explicacion == null)
        return resultado
    }
}

internal object SesionAulaEstudiante : ClienteSesionAula(BuildConfig.URL_SERVIDOR)
