package com.example.mpazpro

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mpazpro.data.local.ActividadEntity
import com.example.mpazpro.data.local.CursoEntity
import com.example.mpazpro.data.local.DocenteEntity
import com.example.mpazpro.data.local.MpazDatabase
import com.example.mpazpro.data.repository.ActividadEstudianteRepository
import com.example.mpazpro.data.repository.EstudianteRepository
import com.example.mpazpro.model.ProgresoEstudiante
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Recorre los repositorios reales sobre Room en memoria; no abre mpaz.db. */
class RecorridoLocalDocenteEstudianteTest {
    @Test fun habilitarResponderRetomarYConsultarResultadosConservaHistorial() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MpazDatabase::class.java).build()
        try {
            val docente = db.docenteDao().insertar(DocenteEntity.soporteRemoto("recorrido@example.test"))
            val curso = db.cursoDao().insertar(CursoEntity(docenteId = docente, nombre = "Curso ficticio"))
            val alumnos = EstudianteRepository(db.estudianteDao(), db.cursoDao(), db.actividadDao())
            val estudiante = alumnos.registrar(curso, docente, "Estudiante ficticio", "", "20983458-8", "1234")
            assertNull(alumnos.autenticar("20983458-8", "0000"))
            assertEquals(estudiante, alumnos.autenticar("20983458-8", "1234"))
            val actividad = db.actividadDao().insertar(ActividadEntity(
                cursoId = curso, asignaturaId = "matematica", titulo = "Sumar",
                instrucciones = "Elige una respuesta", pregunta = "Cuanto es dos mas dos?",
                alternativaA = "4", alternativaB = "3", alternativaC = "5", alternativaD = "6",
                respuestaCorrecta = 0, maxIntentos = 3, explicacion = "Dos y dos son cuatro."
            ))
            val resolver = ActividadEstudianteRepository(db, soloVisibles = true)
            assertTrue(resolver.observarActividades(estudiante, "matematica").first().isEmpty())
            assertEquals(ProgresoEstudiante(), alumnos.observarProgreso(estudiante).first())
            assertNull(db.actividadDao().observarParaContinuar(estudiante, true).first())
            assertEquals(0, db.actividadDao().cambiarVisibilidadLocal(actividad, curso, "matematica", docente + 1, true))
            assertEquals(1, db.actividadDao().cambiarVisibilidadLocal(actividad, curso, "matematica", docente, true))
            assertEquals(actividad, resolver.observarActividades(estudiante, "matematica").first().single().id)
            assertEquals(actividad, db.actividadDao().observarParaContinuar(estudiante, true).first()!!.id)

            val parcial = resolver.enviarRespuesta(estudiante, actividad, 1, 0)
            assertFalse(parcial.finalizada)
            val reabierta = ActividadEstudianteRepository(db, soloVisibles = true)
            assertEquals(1, reabierta.obtenerActividad(estudiante, actividad)!!.second!!.numero)
            assertEquals("", reabierta.obtenerExplicacion(estudiante, actividad))
            assertEquals(ProgresoEstudiante(1, 0, 0), alumnos.observarProgreso(estudiante).first())
            val final = reabierta.enviarRespuesta(estudiante, actividad, 0, 1)
            assertTrue(final.correcta && final.finalizada)
            assertEquals(final, reabierta.enviarRespuesta(estudiante, actividad, 0, 1))
            assertEquals(ProgresoEstudiante(1, 1, 1), alumnos.observarProgreso(estudiante).first())
            assertNull(db.actividadDao().observarParaContinuar(estudiante, true).first())
            val informe = db.intentoActividadDao().observarResultadosActividad(actividad, docente).first().single()
            assertTrue(informe.respondida)
            assertEquals(true, informe.correcta)
            assertEquals(2, informe.intentosUsados)
            val resumen = db.estudianteDao().observarAvancesDocente(docente, true).first().single()
            assertEquals(1, resumen.total)
            assertEquals(1, resumen.completadas)
            assertEquals(1, resumen.correctas)

            assertEquals(1, db.actividadDao().cambiarVisibilidadLocal(actividad, curso, "matematica", docente, false))
            assertNull(reabierta.obtenerActividad(estudiante, actividad))
            assertEquals(ProgresoEstudiante(), alumnos.observarProgreso(estudiante).first())
            assertEquals(ProgresoEstudiante(1, 1, 1), db.actividadDao().observarProgresoEstudiante(estudiante).first())
            assertEquals(final, db.intentoActividadDao().buscar(estudiante, actividad))
            val historial = db.intentoActividadDao().listarHistorialDocente(actividad, docente)
            assertEquals(listOf(1, 2), historial.map { it.numero })
            assertEquals(listOf(1, 0), historial.map { it.respuestaElegida })
            assertTrue(db.intentoActividadDao().listarHistorialDocente(actividad, docente + 1).isEmpty())
        } finally {
            db.close()
        }
    }
}
