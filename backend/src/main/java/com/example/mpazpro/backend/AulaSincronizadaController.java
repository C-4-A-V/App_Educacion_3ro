package com.example.mpazpro.backend;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Profile("aula-sincronizada")
@RestController
class AulaSincronizadaController {
    private final IdentidadEstudianteAulaRepository estudiantes;
    private final CursoDocenteAulaRepository permisos;
    private final CursoCompartidoRepository cursos;
    private final ActividadCompletaRepository actividades;
    private final RespuestaAulaService respuestas;

    AulaSincronizadaController(IdentidadEstudianteAulaRepository estudiantes,
            CursoDocenteAulaRepository permisos, CursoCompartidoRepository cursos,
            ActividadCompletaRepository actividades, RespuestaAulaService respuestas) {
        this.estudiantes = estudiantes;
        this.permisos = permisos;
        this.cursos = cursos;
        this.actividades = actividades;
        this.respuestas = respuestas;
    }

    record Acceso(@NotNull @Pattern(regexp = "[0-9a-f]{64}") String codigo) {}
    record Alumno(String identidad) {}
    record Intento(@NotNull @Min(1) @Max(3) Integer numero,
                   @NotNull @Min(0) @Max(3) Integer respuestaElegida,
                   @NotNull @Min(0) Long creadaEn) {}
    record Historial(@NotNull @Min(1) Long actividadId,
                     @NotNull @Min(0) @Max(3) Integer respuestaCorrecta,
                     @NotNull @Min(1) @Max(3) Integer maxIntentos,
                     @NotNull @Size(min = 1, max = 3) List<@NotNull @Valid Intento> intentos) {}
    record Importacion(int intentosConfirmados) {}

    @PostMapping("/api/docentes/cursos/{cursoId}/alumnos")
    @Transactional
    Alumno habilitar(@PathVariable Long cursoId, @Valid @RequestBody Acceso datos, HttpServletRequest request) {
        autorizarDocente(request, cursoId);
        String hash = hash(datos.codigo());
        var existente = estudiantes.findByHashCodigoAcceso(hash);
        if (existente.isPresent()) {
            if (!existente.get().getCurso().getId().equals(cursoId))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            return new Alumno(existente.get().getIdentificador());
        }
        var alumno = new IdentidadEstudianteAula(UUID.randomUUID(), cursos.getReferenceById(cursoId));
        alumno.registrarCodigo(hash);
        return new Alumno(estudiantes.saveAndFlush(alumno).getIdentificador());
    }

    @PostMapping("/api/alumnos/login")
    @Transactional(readOnly = true)
    Alumno ingresar(@Valid @RequestBody Acceso datos, HttpServletRequest request) {
        var alumno = estudiantes.findByHashCodigoAcceso(hash(datos.codigo()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        var anterior = request.getSession(false);
        if (anterior != null) anterior.invalidate();
        var sesion = request.getSession(true);
        sesion.setMaxInactiveInterval(900);
        sesion.setAttribute("estudianteId", alumno.getIdentificador());
        return new Alumno(alumno.getIdentificador());
    }

    @PostMapping("/api/alumnos/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void salir(HttpServletRequest request) {
        var sesion = request.getSession(false);
        if (sesion != null) sesion.invalidate();
    }

    @PostMapping("/api/docentes/cursos/{cursoId}/alumnos/{identidad}/historial")
    @Transactional
    Importacion importar(@PathVariable Long cursoId, @PathVariable UUID identidad,
            @Valid @RequestBody Historial historial, HttpServletRequest request) {
        autorizarDocente(request, cursoId);
        var alumno = estudiantes.findByIdentificador(identidad.toString())
            .filter(e -> e.getCurso().getId().equals(cursoId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var actividad = actividades.buscarParaRespuesta(historial.actividadId())
            .filter(a -> a.getCursoId().equals(cursoId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!historial.respuestaCorrecta().equals(actividad.getRespuestaCorrecta()) ||
            !historial.maxIntentos().equals(actividad.getMaxIntentos()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La actividad no coincide con el historial local");
        int esperado = 1;
        for (var intento : historial.intentos()) {
            if (intento.numero() != esperado++)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Historial fuera de orden");
            respuestas.importar(new RespuestaAulaRequest(actividad.getId(), cursoId, alumno.getIdentificador(),
                intento.numero(), intento.respuestaElegida()), intento.creadaEn());
        }
        return new Importacion(historial.intentos().size());
    }

    private void autorizarDocente(HttpServletRequest request, Long cursoId) {
        var sesion = request.getSession(false);
        if (sesion == null || !(sesion.getAttribute("docenteAulaId") instanceof Long docente))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (!permisos.existsByDocente_IdAndCurso_Id(docente, cursoId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static String hash(String codigo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(codigo.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
