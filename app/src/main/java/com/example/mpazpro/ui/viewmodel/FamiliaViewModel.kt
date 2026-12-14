package com.example.mpazpro.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mpazpro.data.remote.GestionApi
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.Response

data class AlumnoVinculable(
    val id: String, val nombre: String, val curso: String, val docente: String,
    val retirado: Boolean, val vinculado: Boolean, val pendiente: Boolean
)

data class ProgresoFamiliar(val nombre: String, val curso: String, val realizadas: Int, val total: Int)

data class FamiliaEstado(
    val cargando: Boolean = false,
    val configurado: Boolean = true,
    val sesion: Boolean = false,
    val administrador: Boolean = false,
    val alumnos: List<AlumnoVinculable> = emptyList(),
    val progreso: List<ProgresoFamiliar> = emptyList(),
    val codigo: String? = null,
    val mensaje: String? = null,
    val error: String? = null
)

class FamiliaViewModel : ViewModel() {
    private val api = GestionApi.crear()
    private val mutable = MutableStateFlow(FamiliaEstado(configurado = api != null))
    val estado = mutable.asStateFlow()
    private var sesion: String? = null

    fun ingresar(correo: String, clave: String, familiar: Boolean) = ejecutar { servicio ->
        require(correo.isNotBlank() && clave.isNotBlank()) { "Escribe el correo y la contraseña." }
        val respuesta = servicio.iniciar(datos("email" to correo.trim(), "password" to clave)).cuerpo()
        val nuevaSesion = respuesta.sesion() ?: error("No se recibió una sesión válida.")
        if (familiar) {
            val progreso = leerFamilia(servicio, nuevaSesion)
            sesion = nuevaSesion
            mutable.update { it.copy(sesion = true, progreso = progreso) }
        } else {
            val admin = servicio.administrador(nuevaSesion, JsonObject()).cuerpo()
            val lista = servicio.invitaciones(nuevaSesion, datos("accion" to "listar")).cuerpo()
            sesion = nuevaSesion
            mutable.update { it.copy(sesion = true, administrador = admin, alumnos = leerAlumnos(lista)) }
        }
    }

    fun registrar(correo: String, clave: String, familiar: Boolean) = ejecutar { servicio ->
        require(correo.isNotBlank() && clave.length >= 8) { "Escribe el correo y una contraseña de al menos 8 caracteres." }
        val solicitud = datos("email" to correo.trim(), "password" to clave)
        solicitud.add("data", datos("registro" to if (familiar) "familia" else "docente"))
        servicio.registrar(solicitud).comprobar()
        mutable.update { it.copy(mensaje = "Revisa tu correo y confirma la cuenta antes de ingresar.") }
    }

    fun recuperar(correo: String) = ejecutar { servicio ->
        require(correo.isNotBlank()) { "Escribe tu correo." }
        servicio.recuperar(datos("email" to correo.trim())).comprobar()
        mutable.update { it.copy(mensaje = "Revisa el correo para recuperar tu cuenta.") }
    }

    fun cambiarClave(correo: String, codigo: String, nueva: String) = ejecutar { servicio ->
        require(correo.isNotBlank() && codigo.isNotBlank() && nueva.length >= 8) {
            "Completa el correo, el código y la nueva contraseña."
        }
        val verificacion = servicio.verificar(
            datos("email" to correo.trim(), "token" to codigo.trim(), "type" to "recovery")
        ).cuerpo()
        val autorizacion = verificacion.sesion() ?: error("No se pudo verificar el código.")
        servicio.actualizar(autorizacion, datos("password" to nueva)).comprobar()
        mutable.update { it.copy(mensaje = "Contraseña actualizada. Ya puedes ingresar.") }
    }

    fun actualizarInvitaciones() = gestionar("listar")

    fun invitar(alumno: AlumnoVinculable, correo: String) {
        if (!alumno.retirado) gestionar("invitar", alumno.id, correo.trim())
    }

    fun revocar(alumno: AlumnoVinculable) = gestionar("revocar", alumno.id)

    fun vincular(codigo: String) = ejecutar { servicio ->
        require(codigo.isNotBlank()) { "Escribe el código de invitación." }
        val datos = leerFamilia(servicio, requireSesion(), codigo.trim())
        mutable.update { it.copy(progreso = datos, mensaje = "Vínculo actualizado.") }
    }

    fun actualizarProgreso() = ejecutar { servicio ->
        val datos = leerFamilia(servicio, requireSesion())
        mutable.update { it.copy(progreso = datos) }
    }

    fun salir() {
        if (mutable.value.cargando) return
        sesion = null
        mutable.value = FamiliaEstado(configurado = api != null)
    }

    private fun gestionar(accion: String, alumno: String? = null, correo: String? = null) = ejecutar { servicio ->
        val respuesta = servicio.invitaciones(requireSesion(), datos(
            "accion" to accion, "alumno" to alumno, "correo" to correo
        )).cuerpo()
        mutable.update { it.copy(
            alumnos = leerAlumnos(respuesta), codigo = respuesta.texto("codigo"),
            mensaje = if (accion == "revocar") "Vínculo revocado." else null
        ) }
    }

    private fun ejecutar(trabajo: suspend (GestionApi) -> Unit) {
        val servicio = api ?: return
        if (mutable.value.cargando) return
        mutable.update { it.copy(cargando = true, error = null, mensaje = null, codigo = null) }
        viewModelScope.launch {
            try {
                trabajo(servicio)
            } catch (error: CancellationException) {
                throw error
            } catch (_: IOException) {
                mutable.update { it.copy(error = "No se pudo conectar. Revisa tu conexión e inténtalo de nuevo.") }
            } catch (error: IllegalArgumentException) {
                mutable.update { it.copy(error = error.message) }
            } catch (error: IllegalStateException) {
                mutable.update { it.copy(error = error.message) }
            } catch (_: RuntimeException) {
                mutable.update { it.copy(error = "No se pudo procesar la respuesta del servidor.") }
            } finally {
                mutable.update { it.copy(cargando = false) }
            }
        }
    }

    private suspend fun leerFamilia(servicio: GestionApi, sesion: String, codigo: String? = null): List<ProgresoFamiliar> =
        servicio.familia(sesion, datos("codigo" to codigo)).cuerpo().asJsonArray.map { item ->
            val alumno = item.asJsonObject
            val actividades = alumno.getAsJsonArray("actividades")
            ProgresoFamiliar(
                alumno.texto("nombre").orEmpty(), alumno.texto("curso").orEmpty(),
                actividades?.count { it.asJsonObject.es("completa") } ?: 0,
                actividades?.size() ?: 0
            )
        }

    private fun leerAlumnos(respuesta: JsonObject): List<AlumnoVinculable> =
        respuesta.getAsJsonArray("alumnos")?.map { item ->
            val a = item.asJsonObject
            AlumnoVinculable(
                a.texto("id").orEmpty(), a.texto("nombre").orEmpty(), a.texto("curso").orEmpty(),
                a.texto("docente").orEmpty(), a.es("retirado"), a.es("vinculado"), a.es("pendiente")
            )
        }.orEmpty()

    private fun requireSesion(): String = sesion ?: error("Inicia sesión para continuar.")

    private fun datos(vararg campos: Pair<String, String?>) = JsonObject().apply {
        campos.forEach { (nombre, valor) -> if (valor != null) addProperty(nombre, valor) }
    }

    private fun JsonObject.sesion() = texto("access_token")?.let { "Bearer $it" }
    private fun JsonObject.texto(clave: String) = get(clave)?.takeIf { it.isJsonPrimitive }?.asString
    private fun JsonObject.es(clave: String) = get(clave)?.takeIf { it.isJsonPrimitive }?.asBoolean == true

    private fun <T> Response<T>.cuerpo(): T {
        comprobar()
        return body() ?: error("El servidor no devolvió datos.")
    }

    private fun Response<*>.comprobar() {
        if (isSuccessful) return
        val respuesta = errorBody()?.use { runCatching { JsonParser.parseString(it.string()).asJsonObject }.getOrNull() }
        val codigo = respuesta?.texto("error_code") ?: respuesta?.texto("code")
        error(when {
            codigo == "email_not_confirmed" -> "Confirma tu correo antes de iniciar sesión."
            codigo == "invalid_credentials" -> "El correo o la contraseña son incorrectos."
            code() == 429 -> "Espera antes de volver a solicitar el correo."
            code() == 401 -> "La sesión venció. Vuelve a ingresar."
            code() == 403 -> "La cuenta no tiene permiso para esta acción."
            else -> respuesta?.texto("message") ?: respuesta?.texto("msg") ?: "La operación falló (HTTP ${code()})."
        })
    }
}
