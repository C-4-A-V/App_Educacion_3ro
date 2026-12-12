package com.example.mpazpro.backend;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.Arrays;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Alta explícita para el aula de desarrollo, bajo permiso del docente sobre el curso. */
@Profile("aula-autenticada & sesion-prueba")
@RestController
@RequestMapping("/api/docentes/cursos/{cursoId}/estudiantes")
class RegistroEstudianteDocenteController {
    private final CursoDocenteAulaRepository permisos;
    private final DocenteAulaRepository docentes;
    private final AccesoEstudianteAulaService acceso;
    private final IdentidadEstudianteAulaService identidades;

    RegistroEstudianteDocenteController(CursoDocenteAulaRepository permisos, DocenteAulaRepository docentes,
            AccesoEstudianteAulaService acceso, IdentidadEstudianteAulaService identidades) {
        this.permisos = permisos;
        this.docentes = docentes;
        this.acceso = acceso;
        this.identidades = identidades;
    }

    record Solicitud(@NotBlank @Pattern(regexp = "[0-9]{7,8}-[0-9Kk]") String rut,
                     @NotBlank @Pattern(regexp = "[0-9]{4}") String pin) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    void registrar(@PathVariable Long cursoId, @Valid @RequestBody Solicitud datos, HttpServletRequest solicitud) {
        Long docenteId = SesionDocenteController.docenteId(solicitud);
        if (!docentes.existsById(docenteId)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (!permisos.existsByDocente_IdAndCurso_Id(docenteId, cursoId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        char[] pin = datos.pin().toCharArray();
        try {
            acceso.crearEstudiante(cursoId, datos.rut(), pin, identidades);
        } catch (IllegalArgumentException | DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pudo registrar la cuenta");
        } finally {
            Arrays.fill(pin, '\0');
        }
    }
}
