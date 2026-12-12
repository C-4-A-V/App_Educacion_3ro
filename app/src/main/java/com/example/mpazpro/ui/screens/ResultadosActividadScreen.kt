package com.example.mpazpro.ui.screens

import com.example.mpazpro.ui.theme.DocenteTheme
import com.example.mpazpro.ui.theme.EncabezadoDocente

import com.example.mpazpro.ui.components.BotonVolver

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mpazpro.ui.components.ImagenInteligente
import com.example.mpazpro.ui.viewmodel.ResultadosActividadViewModel

@Composable
fun ResultadosActividadScreen(
    actividadId: Long,
    docenteId: Long,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    resultadosViewModel: ResultadosActividadViewModel = viewModel()
) {
    DocenteTheme {
    val estado by resultadosViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    var mensajeRespaldo by remember(actividadId, docenteId) { mutableStateOf<String?>(null) }
    var guardandoRespaldo by remember(actividadId, docenteId) { mutableStateOf(false) }
    val guardarRespaldo = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            guardandoRespaldo = true
            alcance.launch {
                try {
                    val json = resultadosViewModel.generarRespaldoLocal(actividadId, docenteId)
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri)).use {
                            it.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }
                    mensajeRespaldo = "Respaldo guardado."
                } catch (cancelacion: CancellationException) {
                    throw cancelacion
                } catch (_: Exception) {
                    mensajeRespaldo = "No se pudo guardar el respaldo."
                } finally {
                    guardandoRespaldo = false
                }
            }
        }
    }

    LaunchedEffect(actividadId, docenteId) {
        resultadosViewModel.cargar(
            actividadId = actividadId,
            docenteId = docenteId
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentPadding = PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            BotonVolver(onClick = onVolver) {
                Text("Volver a las actividades")
            }
        }

        val actividad = estado.actividad

        item {
            EncabezadoDocente(
                titulo = actividad?.titulo ?: "Resultados de la actividad",
                detalle = "Una mirada al aprendizaje para orientar los próximos pasos."
            )
        }

        actividad?.let {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Pregunta:",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = it.pregunta,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }

        if (actividad != null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Ayuda para aprender", style = MaterialTheme.typography.titleMedium)
                        Text(if (actividad.maxIntentos == 3) "El estudiante puede pedir esta pista durante la práctica."
                            else "Esta es una evaluación: las pistas no se muestran al estudiante.")
                        OutlinedTextField(
                            value = estado.pistaBorrador,
                            onValueChange = resultadosViewModel::actualizarPista,
                            label = { Text("Pista") },
                            supportingText = { Text("Sugiere una estrategia sin revelar la respuesta. Máximo 500 caracteres.") },
                            isError = estado.pistaBorrador.trim().length > 500,
                            minLines = 2, maxLines = 5,
                            enabled = !estado.guardandoPista,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = resultadosViewModel::guardarPista,
                            enabled = !estado.guardandoPista && estado.pistaBorrador.trim().length <= 500 &&
                                estado.pistaBorrador.trim() != actividad.pista,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text(if (estado.guardandoPista) "Guardando…" else "Guardar pista") }
                        estado.mensajePista?.let { Text(it) }
                    }
                }
            }
            if (estado.estudiantesParaReforzar > 0) {
                item {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Una oportunidad para reforzar", style = MaterialTheme.typography.titleMedium)
                            Text("${estado.estudiantesParaReforzar} estudiantes necesitaron varios intentos o terminaron sin acertar.")
                            Text("Puedes revisar esta pregunta con el curso y probar otra explicación. Estos datos orientan el apoyo; no son un diagnóstico.")
                        }
                    }
                }
            }
        }

        // Tarjeta de Resumen Estadístico para el Docente con Exportación JSON
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Resumen del Curso",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )

                    Text(
                        text = "Respondidas: ${estado.totalRespondidas} de ${estado.totalEstudiantes} estudiantes",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )

                    Text(
                        text = "Aciertos del curso: ${estado.porcentajeAciertoTexto} (${estado.totalCorrectas} correctas · ${estado.totalIncorrectas} incorrectas)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )

                    OutlinedButton(
                        onClick = {
                            val json = resultadosViewModel.generarReporteJson()
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Reporte Actividad - ${estado.actividad?.titulo}")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(Intent.createChooser(intent, "Exportar reporte JSON"))
                        },
                        enabled = !estado.cargando && estado.actividad != null && estado.mensaje == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Exportar reporte JSON")
                    }

                    OutlinedButton(
                        onClick = {
                            mensajeRespaldo = null
                            guardarRespaldo.launch("MPAZ-actividad-$actividadId.json")
                        },
                        enabled = !guardandoRespaldo && !estado.cargando && estado.actividad != null && estado.mensaje == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Guardar historial de intentos")
                    }
                    mensajeRespaldo?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        if (estado.cargando) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        estado.mensaje?.let { mensaje ->
            item {
                Text(
                    text = mensaje,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(onClick = resultadosViewModel::recargar, enabled = !estado.guardandoPista) {
                    Text("Intentar nuevamente")
                }
            }
        }

        item {
            Text(
                text = "Detalle por estudiante",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (!estado.cargando && estado.resultados.isEmpty()) {
            item {
                Text("No hay estudiantes registrados en este curso.")
            }
        }

        items(
            items = estado.resultados,
            key = { it.estudianteId }
        ) { resultado ->
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ImagenInteligente(
                        ruta = resultado.estudianteFoto,
                        descripcion = "Fotografía de ${resultado.estudianteNombre}"
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = resultado.estudianteNombre,
                            style = MaterialTheme.typography.titleMedium
                        )

                        val estadoTexto = when {
                            !resultado.respondida && resultado.intentosUsados > 0 ->
                                "Práctica en curso"

                            !resultado.respondida ->
                                "Pendiente de resolver"

                            resultado.correcta == true ->
                                "¡Correcta! (Alternativa ${
                                    "ABCD".getOrNull(
                                        resultado.respuestaElegida ?: -1
                                    )
                                })"

                            else ->
                                "Incorrecta (Alternativa ${
                                    "ABCD".getOrNull(
                                        resultado.respuestaElegida ?: -1
                                    )
                                })"
                        }

                        Text(
                            text = "Intentos usados: ${resultado.intentosUsados}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        val colorEstado = when {
                            !resultado.respondida -> MaterialTheme.colorScheme.onSurfaceVariant
                            resultado.correcta == true -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.error
                        }

                        Text(
                            text = estadoTexto,
                            color = colorEstado,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
    }
}
