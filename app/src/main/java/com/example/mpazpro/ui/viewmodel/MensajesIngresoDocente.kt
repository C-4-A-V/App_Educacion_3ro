package com.example.mpazpro.ui.viewmodel

import com.example.mpazpro.data.repository.OperacionDocenteRechazada
import com.example.mpazpro.data.repository.SesionDocenteExpirada
import java.io.IOException
import java.net.SocketTimeoutException
import retrofit2.HttpException

internal fun mensajeErrorIngresoDocente(error: Exception, credencialesValidadas: Boolean): String =
    when (error) {
        is OperacionDocenteRechazada -> mensajeErrorIngresoDocente(error.codigo, credencialesValidadas)
        is SesionDocenteExpirada -> mensajeErrorIngresoDocente(401, credencialesValidadas)
        is HttpException -> mensajeErrorIngresoDocente(error.code(), credencialesValidadas)
        is SocketTimeoutException -> "El servidor tardó demasiado en responder. Inténtalo nuevamente."
        is IOException -> "No pudimos conectar con el servidor. Revisa la conexión."
        else -> "No se pudo completar el ingreso. Inténtalo nuevamente."
    }

/** Traduce el rechazo del servidor sin mostrar detalles internos ni credenciales. */
internal fun mensajeErrorIngresoDocente(codigo: Int, credencialesValidadas: Boolean = false): String =
    when (codigo) {
        400 -> "Revisa el correo y los datos ingresados."
        401 -> if (credencialesValidadas) "Tu sesión venció. Vuelve a ingresar."
            else "Correo o contraseña incorrectos. Revisa tus credenciales."
        403 -> "Esta cuenta no tiene permiso para acceder."
        404 -> if (credencialesValidadas)
            "El servidor no encontró los datos necesarios para completar el acceso. Inténtalo más tarde."
            else "No se encontró la cuenta o el servicio de acceso en el servidor. Revisa tu cuenta e inténtalo más tarde."
        429 -> "Demasiados intentos. Espera un momento antes de volver a ingresar."
        in 500..599 -> "El servidor no está disponible en este momento. Inténtalo nuevamente en unos minutos."
        else -> "No se pudo completar el ingreso. Inténtalo nuevamente."
    }
