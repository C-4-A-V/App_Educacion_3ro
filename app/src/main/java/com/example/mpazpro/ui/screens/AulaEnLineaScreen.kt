package com.example.mpazpro.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mpazpro.model.Asignatura
import com.example.mpazpro.ui.components.BotonVolver
import com.example.mpazpro.ui.theme.AventuraTheme
import com.example.mpazpro.ui.viewmodel.AulaEnLineaViewModel

@Composable
fun AulaEnLineaScreen(onVolver: () -> Unit, modelo: AulaEnLineaViewModel = viewModel()) {
    val estado by modelo.estado.collectAsStateWithLifecycle()
    var codigo by remember { mutableStateOf("") }
    LaunchedEffect(estado.conectada) { if (estado.conectada) codigo = "" }
    BackHandler(enabled = estado.ocupada || estado.detalle != null) {
        if (!estado.ocupada) modelo.cerrarPregunta()
    }

    val detalle = estado.detalle
    if (detalle != null) {
        ResolverActividadContenido(
            estado = detalle.copy(enviando = estado.ocupada),
            onVolver = modelo::cerrarPregunta,
            onSeleccionar = modelo::seleccionar,
            onEnviar = modelo::enviar,
            onReintentar = modelo::reintentar,
            mostrarProgreso = false,
            mostrarEstrella = false
        )
        return
    }

    AventuraTheme {
        Surface(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    BotonVolver(onClick = onVolver, enabled = !estado.ocupada) { Text("Volver") }
                    Text("Aula en línea", style = MaterialTheme.typography.headlineMedium)
                }
                if (estado.ocupada) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                estado.mensaje?.let { mensaje -> item { Text(mensaje) } }
                if (!estado.conectada) {
                    item {
                        OutlinedTextField(
                            value = codigo,
                            onValueChange = { codigo = it.take(64) },
                            label = { Text("Código personal de alumno") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !estado.ocupada,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { modelo.entrar(codigo) },
                            enabled = !estado.ocupada && codigo.matches(Regex("[0-9a-fA-F]{64}"))
                        ) { Text("Entrar al aula") }
                    }
                } else {
                    item {
                        Text("Elige una asignatura", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = modelo::salir, enabled = !estado.ocupada) { Text("Cerrar sesión") }
                    }
                    items(Asignatura.entries, key = { it.id }) { asignatura ->
                        OutlinedButton(
                            enabled = !estado.ocupada,
                            onClick = { modelo.consultar(asignatura) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(asignatura.titulo) }
                    }
                    estado.asignatura?.let { asignatura ->
                        item { Text(asignatura.titulo, style = MaterialTheme.typography.titleLarge) }
                        if (!estado.ocupada && estado.mensaje == null && estado.actividades.isEmpty()) {
                            item { Text("Todavía no hay preguntas publicadas.") }
                        }
                    }
                    items(estado.actividades, key = { it.id }) { actividad ->
                        Button(
                            enabled = !estado.ocupada,
                            onClick = { modelo.abrir(actividad.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(actividad.titulo) }
                    }
                }
            }
        }
    }
}
