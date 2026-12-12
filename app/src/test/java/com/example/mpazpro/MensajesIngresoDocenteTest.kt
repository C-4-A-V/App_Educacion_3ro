package com.example.mpazpro

import com.example.mpazpro.ui.viewmodel.mensajeErrorIngresoDocente
import org.junit.Assert.*
import org.junit.Test
import com.example.mpazpro.data.repository.OperacionDocenteRechazada
import com.example.mpazpro.data.repository.SesionDocenteExpirada
import java.io.IOException
import java.net.SocketTimeoutException
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

class MensajesIngresoDocenteTest {
    @Test fun indisponibilidadDelServidorNoSePresentaComoClaveIncorrecta() {
        for (codigo in listOf(500, 502, 503, 504)) {
            val mensaje = mensajeErrorIngresoDocente(codigo)
            assertTrue(mensaje.contains("servidor"))
            assertFalse(mensaje.contains("contraseña"))
            assertFalse(mensaje.contains("Regístrate"))
        }
    }

    @Test fun autenticacionRechazadaYSesionVencidaTienenIndicacionesDistintas() {
        assertTrue(mensajeErrorIngresoDocente(401).contains("credenciales"))
        val expirada = mensajeErrorIngresoDocente(401, credencialesValidadas = true)
        assertTrue(expirada.contains("sesión venció"))
        assertFalse(expirada.contains("incorrectos"))
    }

    @Test fun limitesPermisosYDatosInvalidosNoInvitanACambiarLaClave() {
        assertTrue(mensajeErrorIngresoDocente(400).contains("datos"))
        assertTrue(mensajeErrorIngresoDocente(403).contains("permiso"))
        assertTrue(mensajeErrorIngresoDocente(429).contains("Espera"))
        assertTrue(mensajeErrorIngresoDocente(404).contains("servicio"))
        assertFalse(mensajeErrorIngresoDocente(404).contains("Regístrate"))
        assertFalse(mensajeErrorIngresoDocente(404, true).contains("Revisa tu cuenta"))
        assertFalse(mensajeErrorIngresoDocente(418).contains("contraseña"))
    }

    @Test fun erroresDeLoginYCatalogoUsanLaMismaInterpretacionHttp() {
        val login = OperacionDocenteRechazada(503)
        val catalogo = HttpException(Response.error<Unit>(503, "detalle interno".toResponseBody()))
        assertEquals(mensajeErrorIngresoDocente(login, false), mensajeErrorIngresoDocente(catalogo, true))
        assertFalse(mensajeErrorIngresoDocente(catalogo, true).contains("detalle interno"))
        assertTrue(mensajeErrorIngresoDocente(SesionDocenteExpirada(), true).contains("sesión venció"))
        assertTrue(mensajeErrorIngresoDocente(SesionDocenteExpirada(), false).contains("credenciales"))
    }

    @Test fun demoraConexionYFalloInternoNoSeConfundenConCredenciales() {
        assertTrue(mensajeErrorIngresoDocente(SocketTimeoutException(), false).contains("tardó demasiado"))
        assertTrue(mensajeErrorIngresoDocente(IOException(), false).contains("conexión"))
        val interno = mensajeErrorIngresoDocente(IllegalStateException("dato privado"), true)
        assertFalse(interno.contains("dato privado"))
        assertFalse(interno.contains("conexión"))
        assertFalse(interno.contains("contraseña"))
    }
}
