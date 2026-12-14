package com.example.mpazpro.data.remote

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/** Pruebas de estado del cliente con Auth simulado. NO son pruebas HTTPS/GoTrue. */
class ClienteSupabaseTest {
    private val uno = "10000000-0000-0000-0000-000000000001"
    private val dos = "10000000-0000-0000-0000-000000000002"
    private fun sesion(id: String = uno, token: String = "token-ensayo") =
        SupabaseSesion(token,"refresh-ensayo",3600,SupabaseUsuario(id,"ficticio@example.invalid"))
    private class Auth : SupabaseAuthApi {
        var login: suspend () -> Response<SupabaseSesion> = { error("Configura respuesta de ensayo") }
        var signup: suspend () -> Response<SupabaseSesion> = { login() }
        var refresh: suspend () -> Response<SupabaseSesion> = { login() }
        var logout: suspend () -> Response<Unit> = { Response.success(Unit) }
        var renovaciones = 0
        override suspend fun anonimo(datos: Map<String,String>) = signup()
        override suspend fun registrar(datos: SupabaseCredenciales) = signup()
        override suspend fun entrar(datos: SupabaseCredenciales) = login()
        override suspend fun renovar(datos: SupabaseRefresh): Response<SupabaseSesion> { renovaciones++;return refresh() }
        override suspend fun salir(bearer: String) = logout()
    }
    private fun cliente(auth: Auth, reloj: () -> Long = { 0L }) =
        ClienteSupabase("https://ensayo.supabase.co/","sb_publishable_solo_ensayo",authPrueba=auth,reloj=reloj)

    @Test fun rechazaClavesSecretasYHttp() {
        for (key in listOf("sb_secret_nunca","no-es-clave","eyJ.e30.firma")) {
            assertThrows(IllegalArgumentException::class.java) { ClienteSupabase("https://ensayo.supabase.co/",key) }
        }
        assertThrows(IllegalArgumentException::class.java) { ClienteSupabase("http://example.org/","sb_publishable_ensayo") }
    }
    @Test fun sinIngresoNoEntregaBearer() = runBlocking {
        try { cliente(Auth()).bearer();fail("Debe exigir ingreso") } catch (_: SesionSupabaseNoDisponible) { }
    }
    @Test fun confirmacionPendienteNoInventaSesion() = runBlocking {
        val auth=Auth().apply { signup={Response.success(SupabaseSesion(null,null,null,null))} }
        val c=cliente(auth)
        try { c.registrar("ficticio@example.invalid","ensayo-no-real");fail("Falta confirmar correo") }
        catch (_: ConfirmacionCorreoNecesaria) { }
        try { c.bearer();fail("No debe quedar autenticado") } catch (_: SesionSupabaseNoDisponible) { }
    }
    @Test fun cambioDeCuentaRechazadoNoConservaCuentaAnterior() = runBlocking {
        val auth=Auth().apply { login={Response.success(sesion())} };val c=cliente(auth)
        c.entrar("a@example.invalid","ensayo");assertEquals("Bearer token-ensayo",c.bearer())
        auth.login={Response.error(400,"{}".toResponseBody("application/json".toMediaType()))}
        try { c.entrar("b@example.invalid","incorrecta");fail("Debe rechazar") } catch (_: HttpException) { }
        try { c.bearer();fail("Debe estar cerrada") } catch (_: SesionSupabaseNoDisponible) { }
    }
    @Test fun renuevaTokenYConservaIdentidad() = runBlocking {
        var ahora=0L;val auth=Auth().apply { login={Response.success(sesion())} };val c=cliente(auth){ahora}
        c.entrar("a@example.invalid","ensayo");ahora=3_600_000
        auth.refresh={Response.success(sesion(token="renovado-ensayo"))}
        assertEquals("Bearer renovado-ensayo",c.bearer());assertEquals(1,auth.renovaciones)
    }
    @Test fun cierreSinConexionEliminaTokens() = runBlocking {
        val auth=Auth().apply { login={Response.success(sesion())};logout={throw IOException("sin red de ensayo")} };val c=cliente(auth)
        c.entrar("a@example.invalid","ensayo")
        try { c.salir();fail("Error de red esperado") } catch (_: IOException) { }
        try { c.bearer();fail("No debe conservar token") } catch (_: SesionSupabaseNoDisponible) { }
    }
    @Test fun respuestaDeLoginTardiaNoReabreSesionCerrada() = runBlocking {
        val iniciada=CompletableDeferred<Unit>();val devolver=CompletableDeferred<Unit>()
        val auth=Auth().apply { login={iniciada.complete(Unit);devolver.await();Response.success(sesion())} };val c=cliente(auth)
        val trabajo=async { try { c.entrar("a@example.invalid","ensayo");false } catch (_: IllegalStateException) { true } }
        iniciada.await();c.limpiar();devolver.complete(Unit)
        assertTrue(trabajo.await())
        try { c.bearer();fail("Ingreso tardío no autorizado") } catch (_: SesionSupabaseNoDisponible) { }
    }
    @Test fun tokensYClavesNoAparecenEnToString() {
        assertFalse(SupabaseCredenciales("a@example.invalid","secreto-ensayo").toString().contains("secreto-ensayo"))
        assertFalse(sesion().toString().contains("token-ensayo"))
    }
}
