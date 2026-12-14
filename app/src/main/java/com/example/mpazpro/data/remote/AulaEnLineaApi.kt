package com.example.mpazpro.data.remote

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

data class CodigoAlumno(val codigo: String) {
    override fun toString() = "CodigoAlumno([oculto])"
}

data class AlumnoEnLinea(val identidad: String)
data class RespuestaAlumnoEnLinea(val actividadId: Long, val numero: Int, val respuestaElegida: Int)

interface AulaEnLineaApi {
    @POST("api/alumnos/login")
    suspend fun entrar(@Body datos: CodigoAlumno): AlumnoEnLinea

    @POST("api/alumnos/logout")
    suspend fun salir(): Response<Unit>

    @GET("api/alumnos/actividades")
    suspend fun actividades(@Query("asignaturaId") asignatura: String): List<ActividadRemotaEstudiante>

    @GET("api/alumnos/actividades/{id}")
    suspend fun actividad(@Path("id") id: Long): ActividadRemotaEstudiante

    @GET("api/alumnos/respuestas/{id}")
    suspend fun estado(@Path("id") id: Long): Response<ResultadoRespuestaAula>

    @POST("api/alumnos/respuestas")
    suspend fun responder(@Body datos: RespuestaAlumnoEnLinea): ResultadoRespuestaAula
}

class ClienteAulaEnLinea(baseUrl: String) {
    private val cookies = CookiesSesion()
    private val url = baseUrl.toHttpUrl()

    init {
        require(url.isHttps)
    }

    val api: AulaEnLineaApi = Retrofit.Builder().baseUrl(url)
        .client(OkHttpClient.Builder().cookieJar(cookies)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .addInterceptor { cadena ->
                impedirSpringDuranteTransicion()
                cadena.proceed(cadena.request())
            }
            .build())
        .addConverterFactory(GsonConverterFactory.create())
        .build().create(AulaEnLineaApi::class.java)

    fun limpiarSesion() = cookies.limpiar()
}
