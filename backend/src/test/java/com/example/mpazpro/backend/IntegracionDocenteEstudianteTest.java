package com.example.mpazpro.backend;

import static org.junit.jupiter.api.Assertions.*;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles({"aula-autenticada", "sesion-prueba"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:integracion_docente_estudiante;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
class IntegracionDocenteEstudianteTest {
    @LocalServerPort int puerto;

    @Test void altaAutorizadaPublicacionRespuestaYProgreso() throws Exception {
        String raiz = "http://127.0.0.1:" + puerto;
        var docente = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        var otro = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        var alumno = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        String cuenta = "{\"correo\":\"profesor@ejemplo.cl\",\"clave\":\"clave-segura-profesor\"}";
        String otra = "{\"correo\":\"otro@ejemplo.cl\",\"clave\":\"clave-segura-profesor\"}";
        assertEquals(201, post(docente, raiz + "/api/docentes/sesion/registro", cuenta, null).statusCode());
        assertEquals(201, post(otro, raiz + "/api/docentes/sesion/registro", otra, null).statusCode());
        assertEquals(200, post(docente, raiz + "/api/docentes/sesion/login", cuenta, null).statusCode());
        assertEquals(200, post(otro, raiz + "/api/docentes/sesion/login", otra, null).statusCode());
        var curso = post(docente, raiz + "/api/docentes/cursos", "{\"seccion\":\"Z\"}", null);
        assertEquals(201, curso.statusCode());
        var json = new tools.jackson.databind.ObjectMapper();
        long id = json.readTree(curso.body()).get("id").asLong();
        String ruta = raiz + "/api/docentes/cursos/" + id;
        String alumnoDatos = "{\"rut\":\"20983458-8\",\"pin\":\"1234\"}";
        assertEquals(401, post(alumno, ruta + "/estudiantes", alumnoDatos, null).statusCode());
        assertEquals(404, post(otro, ruta + "/estudiantes", alumnoDatos, null).statusCode());
        assertEquals(400, post(docente, ruta + "/estudiantes", "{\"rut\":\"invalido\",\"pin\":\"1\"}", null).statusCode());
        assertEquals(201, post(docente, ruta + "/estudiantes", alumnoDatos, null).statusCode());
        assertEquals(409, post(docente, ruta + "/estudiantes", alumnoDatos, null).statusCode());
        String actividad = "{\"cursoId\":" + id + ",\"asignaturaId\":\"ciencias\",\"titulo\":\"Pregunta\","
            + "\"instrucciones\":\"Lee\",\"pregunta\":\"¿Qué?\",\"alternativaA\":\"Uno\",\"alternativaB\":\"Dos\","
            + "\"alternativaC\":\"Tres\",\"alternativaD\":\"Cuatro\",\"respuestaCorrecta\":0,"
            + "\"maxIntentos\":3,\"explicacion\":\"Porque\",\"pista\":\"\"}";
        var publicacion = post(docente, ruta + "/publicaciones", actividad, UUID.randomUUID().toString());
        assertEquals(201, publicacion.statusCode());
        long actividadId = json.readTree(publicacion.body()).get("actividadId").asLong();
        String sesion = raiz + "/api/sesion-estudiante-prueba";
        var login = post(alumno, sesion + "/login", alumnoDatos, null);
        assertEquals(200, login.statusCode());
        assertEquals(id, json.readTree(login.body()).get("cursoId").asLong());
        assertTrue(get(alumno, sesion + "/actividades?asignaturaId=ciencias").body().contains("Pregunta"));
        String respuesta = "{\"actividadId\":" + actividadId + ",\"numero\":1,\"respuestaElegida\":0}";
        assertEquals(200, post(alumno, sesion + "/respuestas", respuesta, null).statusCode());
        assertTrue(get(alumno, sesion + "/actividades/progreso?asignaturaId=ciencias").body().contains("\"correctas\":1"));
        assertTrue(get(docente, ruta + "/actividades/" + actividadId + "/resultados").body().contains("\"correctas\":1"));
    }

    private HttpResponse<String> post(HttpClient cliente, String url, String cuerpo, String clave) throws Exception {
        var solicitud = HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(cuerpo));
        if (clave != null) solicitud.header("Idempotency-Key", clave);
        return cliente.send(solicitud.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(HttpClient cliente, String url) throws Exception {
        return cliente.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
