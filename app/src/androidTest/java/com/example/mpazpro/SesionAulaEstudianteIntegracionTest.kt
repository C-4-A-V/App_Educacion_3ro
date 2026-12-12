package com.example.mpazpro

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mpazpro.data.remote.ClienteSesionAula
import com.example.mpazpro.data.repository.PreferenciasAulaEstudiante
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class SesionAulaEstudianteIntegracionTest {
    @Test fun autenticaCursoYRecuperaRespuestaPendienteConLaMismaSesion() = runBlocking {
        val job = SupervisorJob()
        val archivo = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "sesion_real_${UUID.randomUUID()}.preferences_pb")
        val servidor = MockWebServer()
        servidor.start()
        try {
            val prefs = PreferenciasAulaEstudiante(PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job), produceFile = { archivo }))
            val cliente = ClienteSesionAula(servidor.url("/").newBuilder().host("127.0.0.1").build().toString())
            val catalogo = UUID.randomUUID().toString()

            servidor.enqueue(MockResponse().setHeader("Set-Cookie", "JSESSIONID=sesion; Path=/; HttpOnly")
                .setHeader("Content-Type", "application/json").setBody("{\"autenticado\":true,\"cursoId\":8}"))
            cliente.entrar(1, catalogo, 8, "20983458-8", "1234")
            assertEquals("/api/sesion-estudiante-prueba/login", servidor.takeRequest().path)

            try {
                cliente.listar(2, "lenguaje")
                fail("No debe reutilizarse la sesión de otro perfil")
            } catch (_: IllegalStateException) {}

            servidor.enqueue(MockResponse().setResponseCode(503))
            try {
                cliente.responder(1, 7, 1, 0, prefs)
                fail("La respuesta debe quedar pendiente")
            } catch (_: retrofit2.HttpException) {}
            val primera = servidor.takeRequest()
            assertEquals("JSESSIONID=sesion", primera.getHeader("Cookie"))
            val cuerpo = primera.body.readUtf8()
            assertFalse(cuerpo.contains("cursoId"))
            assertFalse(cuerpo.contains("estudianteToken"))

            servidor.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
                "{\"numero\":1,\"respuestaElegida\":0,\"correcta\":true,\"finalizada\":true,\"respuestaCorrecta\":0,\"explicacion\":\"Bien\"}"))
            assertTrue(requireNotNull(cliente.recuperar(1, 7, prefs)).correcta)
            assertEquals(cuerpo, servidor.takeRequest().body.readUtf8())
            assertNull(prefs.pendiente(1, catalogo, 7))
            cliente.limpiar()
            try {
                cliente.listar(1, "lenguaje")
                fail("Cerrar sesión debe bloquear el acceso")
            } catch (_: IllegalStateException) {}
        } finally {
            job.cancelAndJoin()
            servidor.shutdown()
            archivo.delete()
        }
    }

    @Test fun rechazaSesionDeCursoDistinto() = runBlocking {
        val servidor = MockWebServer()
        servidor.start()
        try {
            val cliente = ClienteSesionAula(servidor.url("/").newBuilder().host("127.0.0.1").build().toString())
            servidor.enqueue(MockResponse().setHeader("Set-Cookie", "JSESSIONID=sesion; Path=/")
                .setHeader("Content-Type", "application/json").setBody("{\"autenticado\":true,\"cursoId\":9}"))
            servidor.enqueue(MockResponse().setResponseCode(200))
            try {
                cliente.entrar(1, UUID.randomUUID().toString(), 8, "20983458-8", "1234")
                fail("Debe rechazar otro curso")
            } catch (_: IllegalStateException) {}
            assertEquals("/api/sesion-estudiante-prueba/login", servidor.takeRequest().path)
            assertEquals("/api/sesion-estudiante-prueba/logout", servidor.takeRequest().path)
            try {
                cliente.listar(1, "lenguaje")
                fail("La sesión rechazada no debe usarse")
            } catch (_: IllegalStateException) {}
        } finally { servidor.shutdown() }
    }
}
