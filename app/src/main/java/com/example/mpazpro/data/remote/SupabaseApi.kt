package com.example.mpazpro.data.remote

import com.example.mpazpro.BuildConfig
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/** No imprime contraseñas, tokens ni datos de menores. Nunca contiene una service_role. */
class SupabaseCredenciales(val email: String, val password: String, val data: Map<String,String>? = null) {
    override fun toString() = "SupabaseCredenciales([oculto])"
}
class SupabaseRefresh(val refresh_token: String) {
    override fun toString() = "SupabaseRefresh([oculto])"
}
class SupabaseMetadatos(val nombre: String? = null)
class SupabaseUsuario(val id: String, val email: String?, val is_anonymous: Boolean = false, val user_metadata: SupabaseMetadatos? = null)
class SupabaseSesion(
    val access_token: String?, val refresh_token: String?,
    val expires_in: Long?, val user: SupabaseUsuario?
) { override fun toString() = "SupabaseSesion([oculto])" }
class ConfirmacionCorreoNecesaria : IOException("Confirma tu correo antes de ingresar")
class SesionSupabaseNoDisponible : IOException("Inicia sesión para sincronizar")

internal interface SupabaseAuthApi {
    @POST("auth/v1/signup") suspend fun anonimo(@Body datos: Map<String,String> = emptyMap()): Response<SupabaseSesion>
    @POST("auth/v1/signup") suspend fun registrar(@Body datos: SupabaseCredenciales): Response<SupabaseSesion>
    @POST("auth/v1/token?grant_type=password") suspend fun entrar(@Body datos: SupabaseCredenciales): Response<SupabaseSesion>
    @POST("auth/v1/token?grant_type=refresh_token") suspend fun renovar(@Body datos: SupabaseRefresh): Response<SupabaseSesion>
    @POST("auth/v1/logout?scope=local") suspend fun salir(@Header("Authorization") bearer: String): Response<Unit>
}

/** Cuerpos RPC conservan la clave de operación; nunca reenvían una mutación a escondidas. */
internal interface SupabaseRpcApi {
    @POST("rest/v1/rpc/mpaz_catalogo") suspend fun catalogo(@Body vacio: Map<String,String> = emptyMap()): IdentidadCatalogoServidor
    @POST("rest/v1/rpc/mpaz_docente_perfil") suspend fun perfil(@Header("Authorization") token: String, @Body datos: Map<String,String?>): PerfilDocenteRemoto
    @POST("rest/v1/rpc/mpaz_cursos") suspend fun cursos(@Header("Authorization") token: String, @Body vacio: Map<String,String> = emptyMap()): List<CursoDocenteRemoto>
    @POST("rest/v1/rpc/mpaz_crear_curso") suspend fun crearCurso(@Header("Authorization") token: String, @Body datos: Map<String,String>): CursoDocenteRemoto
    @POST("rest/v1/rpc/mpaz_guardar_pregunta") suspend fun publicar(@Header("Authorization") token: String, @Body datos: PublicacionSupabase): RespuestaPublicacion
    @POST("rest/v1/rpc/mpaz_visibilidad") suspend fun visibilidad(@Header("Authorization") token: String, @Body datos: VisibilidadSupabase): Response<Unit>
    @POST("rest/v1/rpc/mpaz_estado_publicacion") suspend fun estadoPublicacion(@Header("Authorization") token: String, @Body datos: ClavePublicacionSupabase): EstadoClavePublicacion?
    @POST("rest/v1/rpc/mpaz_actividades_docente") suspend fun actividades(@Header("Authorization") token: String, @Body datos: CursoAsignaturaSupabase): List<ActividadRemotaEstudiante>
    @POST("rest/v1/rpc/mpaz_guardar_estudiante") suspend fun guardarEstudiante(@Header("Authorization") token: String, @Body datos: AltaEstudianteSupabase): EstudianteSupabase
    @POST("rest/v1/rpc/mpaz_estudiantes") suspend fun estudiantes(@Header("Authorization") token: String, @Body datos: Map<String,Long>): List<EstudianteSupabase>
    @POST("rest/v1/rpc/mpaz_resultados") suspend fun resultados(@Header("Authorization") token: String, @Body datos: Map<String,Long>): List<ResultadoEstudianteSupabase>
    @POST("rest/v1/rpc/mpaz_ingreso_estudiante") suspend fun ingresoEstudiante(@Header("Authorization") token: String, @Body datos: AccesoAlumnoSupabase): IngresoAlumnoSupabase
    @POST("rest/v1/rpc/mpaz_salida_estudiante") suspend fun salidaEstudiante(@Header("Authorization") token: String, @Body vacio: Map<String,String> = emptyMap()): Response<Unit>
    @POST("rest/v1/rpc/mpaz_actividades_estudiante") suspend fun actividadesEstudiante(@Header("Authorization") token: String, @Body datos: Map<String,String?>): List<ActividadRemotaEstudiante>
    @POST("rest/v1/rpc/mpaz_estado_respuesta") suspend fun estadoRespuesta(@Header("Authorization") token: String, @Body datos: Map<String,Long>): ResultadoRespuestaAula?
    @POST("rest/v1/rpc/mpaz_responder") suspend fun responder(@Header("Authorization") token: String, @Body datos: RespuestaSupabase): ResultadoRespuestaAula
    @POST("rest/v1/rpc/mpaz_progreso") suspend fun progreso(@Header("Authorization") token: String, @Body datos: Map<String,String?>): com.example.mpazpro.model.ProgresoEstudiante
}

internal data class PublicacionSupabase(val p_curso: Long, val p_operacion: String, val p_datos: SolicitudPublicacion,
    val p_visible: Boolean = true, val p_version: Long? = null)
internal data class VisibilidadSupabase(val p_curso: Long, val p_operacion: String, val p_visible: Boolean, val p_retirada: Boolean)
internal data class ClavePublicacionSupabase(val p_curso: Long, val p_operacion: String)
internal data class CursoAsignaturaSupabase(val p_curso: Long, val p_asignatura: String)
internal class AltaEstudianteSupabase(val p_curso: Long, val p_operacion: String, val p_nombre: String, val p_rut: String, val p_pin: String) {
    override fun toString() = "AltaEstudianteSupabase([oculto])"
}
class EstudianteSupabase(val id: String, val cursoId: Long, val nombre: String, val rut: String, val retirado: Boolean = false) {
    override fun toString() = "EstudianteSupabase([oculto])"
}
class IntentoSupabase(val actividadId: Long, val numero: Int, val respuestaElegida: Int, val correcta: Boolean, val finalizada: Boolean)
class ResultadoEstudianteSupabase(val estudianteId: String, val nombre: String, val progreso: com.example.mpazpro.model.ProgresoEstudiante,
    val historial: List<IntentoSupabase>) {
    override fun toString() = "ResultadoEstudianteSupabase([oculto])"
}

/** Memoria de proceso. Al reabrir se solicita ingreso; Room y su historial permanecen intactos.
 * Ninguna contraseña se guarda. La futura persistencia cifrada de tokens requiere otro ensayo.
 */
class ClienteSupabase internal constructor(
    baseUrl: String, clavePublica: String, permitirLocal: Boolean = false,
    authPrueba: SupabaseAuthApi? = null,
    private val reloj: () -> Long = System::currentTimeMillis
) {
    private val url = baseUrl.toHttpUrl()
    private val mutex = Mutex()
    @Volatile private var sesion: SupabaseSesion? = null
    @Volatile private var venceEn = 0L
    @Volatile private var generacion = 0L
    init {
        require(url.isHttps || (permitirLocal && BuildConfig.DEBUG && url.host == "127.0.0.1"))
        require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null)
        require(clavePublica.startsWith("sb_publishable_") || esClaveAnon(clavePublica)) {
            "Usa únicamente una publishable key o una anon key pública"
        }
    }
    private val http = OkHttpClient.Builder().retryOnConnectionFailure(false)
        .followRedirects(false).followSslRedirects(false)
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("apikey", clavePublica).build()) }.build()
    private val retrofit = Retrofit.Builder().baseUrl(url).client(http).addConverterFactory(GsonConverterFactory.create()).build()
    private val auth = authPrueba ?: retrofit.create(SupabaseAuthApi::class.java)
    internal val rpc = retrofit.create(SupabaseRpcApi::class.java)

    internal suspend fun prepararAnonimo() = mutex.withLock {
        if (sesion == null) {
            val revision = generacion
            val valor = obtener(auth.anonimo())
            require(valor.user?.is_anonymous == true)
            guardar(valor,revision)
        } else check(sesion?.user?.is_anonymous == true)
    }

    suspend fun registrar(correo: String, clave: String, nombre: String? = null) = mutex.withLock {
        limpiar()
        val revision = generacion
        val datos = obtener(auth.registrar(SupabaseCredenciales(correo.trim(),clave,nombre?.let { mapOf("nombre" to it.trim()) })))
        // Si no hay sesión, NO inventar un ID ni considerar autenticada la cuenta.
        if (datos.access_token.isNullOrBlank()) throw ConfirmacionCorreoNecesaria()
        guardar(datos, revision)
    }
    suspend fun entrar(correo: String, clave: String) = mutex.withLock {
        limpiar()
        val revision = generacion
        guardar(obtener(auth.entrar(SupabaseCredenciales(correo.trim(),clave))), revision)
    }
    suspend fun bearer(): String = mutex.withLock {
        val actual = sesion ?: throw SesionSupabaseNoDisponible()
        val revision = generacion
        if (reloj() >= venceEn) {
            try { guardar(obtener(auth.renovar(SupabaseRefresh(requireNotNull(actual.refresh_token)))), revision) }
            catch (e: HttpException) {
                if (e.code() in listOf(400,401,403)) limpiar()
                throw e
            }
        }
        "Bearer " + requireNotNull(sesion?.access_token)
    }
    internal suspend fun usuarioActual(): SupabaseUsuario = mutex.withLock {
        requireNotNull(sesion?.user) { "Inicia sesión para sincronizar" }
    }
    suspend fun salir() = mutex.withLock {
        val token = sesion?.access_token
        limpiar() // El cierre local no depende de la red.
        if (token != null) {
            val respuesta = auth.salir("Bearer $token")
            if (!respuesta.isSuccessful) throw HttpException(respuesta)
        }
    }
    @Synchronized fun limpiar() { generacion++; sesion = null; venceEn = 0 }
    @Synchronized private fun guardar(valor: SupabaseSesion, revision: Long) {
        check(revision == generacion) { "La sesión cambió" }
        require(!valor.access_token.isNullOrBlank() && !valor.refresh_token.isNullOrBlank())
        require(UUID.fromString(requireNotNull(valor.user).id).toString() == valor.user.id)
        require((valor.expires_in ?: 0) in 31..86400)
        check(sesion == null || sesion?.user?.id == valor.user.id) { "La identidad cambió" }
        sesion=valor
        venceEn=reloj()+(requireNotNull(valor.expires_in)-30)*1000
    }
    private fun <T> obtener(respuesta: Response<T>): T {
        if (!respuesta.isSuccessful) throw HttpException(respuesta)
        return requireNotNull(respuesta.body())
    }
    private fun esClaveAnon(clave: String): Boolean = try {
        val partes = clave.split('.')
        partes.size == 3 && com.google.gson.JsonParser.parseString(String(java.util.Base64.getUrlDecoder().decode(partes[1])))
            .asJsonObject.get("role")?.asString == "anon"
    } catch (_: Exception) { false }
}

internal object SupabaseDirecto {
    // La integración aún no debe activarse en un APK de entrega.
    val configurado: Boolean get() = BuildConfig.DEBUG && BuildConfig.SUPABASE_URL.isNotBlank()
    val docente: ClienteSupabase by lazy { ClienteSupabase(BuildConfig.SUPABASE_URL,BuildConfig.SUPABASE_CLAVE_PUBLICA) }
    val alumno: ClienteAlumnoSupabase by lazy {
        ClienteAlumnoSupabase(ClienteSupabase(BuildConfig.SUPABASE_URL,BuildConfig.SUPABASE_CLAVE_PUBLICA))
    }
}
