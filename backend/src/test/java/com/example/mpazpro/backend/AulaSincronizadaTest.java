package com.example.mpazpro.backend;

import static org.junit.jupiter.api.Assertions.*;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("supabase")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:aula_sincronizada_test;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.default_schema=PUBLIC"
})
class AulaSincronizadaTest {
    @LocalServerPort int puerto;
    @Autowired PublicacionActividadService publicador;
    @Autowired IntentoAulaRepository intentos;

    @Test void importaYComparteElProgresoEntreDosSesionesDelMismoAlumno() throws Exception {
        var docente = cliente();
        var primero = cliente();
        var segundo = cliente();
        var desconocido = cliente();
        String credenciales = "{\"correo\":\"aula@example.test\",\"clave\":\"clave-de-prueba\"}";
        assertEquals(201, enviar(docente, "/api/docentes/sesion/registro", credenciales).statusCode());
        assertEquals(200, enviar(docente, "/api/docentes/sesion/login", credenciales).statusCode());
        var curso = enviar(docente, "/api/docentes/cursos", "{\"seccion\":\"B\"}");
        assertEquals(201, curso.statusCode());
        long cursoId = Long.parseLong(curso.body().replaceFirst(".*\"id\":(\\d+).*", "$1"));
        String alumnos = "/api/docentes/cursos/" + cursoId + "/alumnos";
        byte[] token = new byte[32];
        new SecureRandom().nextBytes(token);
        String acceso = "{\"codigo\":\"" + HexFormat.of().formatHex(token) + "\"}";
        assertEquals(401, enviar(desconocido, alumnos, acceso).statusCode());
        var creado = enviar(docente, alumnos, acceso);
        assertEquals(200, creado.statusCode());
        assertEquals(creado.body(), enviar(docente, alumnos, acceso).body());
        UUID identidad = UUID.fromString(creado.body().replaceFirst(".*\"identidad\":\"([^\"]+)\".*", "$1"));
        long actividadId = publicador.publicar(UUID.randomUUID().toString(), new ActividadCompletaRequest(
            cursoId, "matematica", "Suma", "Escoge una respuesta", "Cuánto es dos más uno",
            "Tres", "Dos", "Uno", "Cuatro", 0, 3, "Dos más uno son tres", "")).actividadId();

        String ruta = alumnos + "/" + identidad + "/historial";
        String historial = """
            {"actividadId":%d,"respuestaCorrecta":0,"maxIntentos":3,
             "intentos":[{"numero":1,"respuestaElegida":1,"creadaEn":42}]}
            """.formatted(actividadId);
        assertEquals(401, enviar(desconocido, ruta, historial).statusCode());
        assertEquals(409, enviar(docente, ruta, historial.replace("\"respuestaCorrecta\":0", "\"respuestaCorrecta\":2")).statusCode());
        assertEquals(200, enviar(docente, ruta, historial).statusCode());
        assertEquals(200, enviar(docente, ruta, historial).statusCode());
        assertEquals(1, intentos.count());
        String estado = "/api/alumnos/respuestas/" + actividadId;
        assertEquals(401, enviar(primero, estado, null).statusCode());
        assertEquals(200, enviar(primero, "/api/alumnos/login", acceso).statusCode());
        assertEquals(200, enviar(segundo, "/api/alumnos/login", acceso).statusCode());
        assertTrue(enviar(primero, estado, null).body().contains("\"numero\":1"));
        assertTrue(enviar(segundo, estado, null).body().contains("\"numero\":1"));
        var nueva = enviar(segundo, "/api/alumnos/respuestas",
            "{\"actividadId\":" + actividadId + ",\"numero\":2,\"respuestaElegida\":0}");
        assertEquals(200, nueva.statusCode());
        assertTrue(enviar(primero, estado, null).body().contains("\"numero\":2"));
        assertTrue(enviar(primero, "/api/alumnos/actividades/progreso", null).body().contains("\"completadas\":1"));
        assertEquals(2, intentos.count());
    }

    private HttpClient cliente() { return HttpClient.newBuilder().cookieHandler(new CookieManager()).build(); }

    private HttpResponse<String> enviar(HttpClient cliente, String ruta, String json) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + puerto + ruta));
        if (json != null) request.header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json));
        return cliente.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
