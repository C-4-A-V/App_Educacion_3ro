package com.example.mpazpro.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mpazpro.ui.viewmodel.AlumnoVinculable
import com.example.mpazpro.ui.viewmodel.FamiliaViewModel

@Composable
fun VinculacionSupabaseScreen(familiar: Boolean, onVolver: () -> Unit, modelo: FamiliaViewModel = viewModel()) {
    val estado by modelo.estado.collectAsStateWithLifecycle()
    var correo by rememberSaveable { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var codigo by remember { mutableStateOf("") }
    var busqueda by rememberSaveable { mutableStateOf("") }
    var recuperar by rememberSaveable { mutableStateOf(false) }
    var alumno by remember { mutableStateOf<AlumnoVinculable?>(null) }
    var revocar by remember { mutableStateOf<AlumnoVinculable?>(null) }
    var destinatario by remember { mutableStateOf("") }
    val habilitado = !estado.cargando

    LazyColumn(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row {
                TextButton(onClick = onVolver) { Text("Volver") }
                if (estado.sesion) TextButton(onClick = modelo::salir, enabled = habilitado) { Text("Cerrar sesión") }
            }
            Text(
                when {
                    familiar -> "Apoderado"
                    estado.administrador -> "Vincular apoderados · Administración"
                    else -> "Vincular apoderados"
                },
                style = MaterialTheme.typography.headlineSmall
            )
            if (estado.cargando) LinearProgressIndicator(Modifier.fillMaxWidth())
            estado.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            estado.mensaje?.let { Text(it) }
        }

        if (!estado.configurado) {
            item { Text("Configura la clave publicable de Supabase indicada en el README y recompila el proyecto.") }
        } else if (!estado.sesion) {
            item {
                OutlinedTextField(correo, { correo = it }, Modifier.fillMaxWidth(), label = { Text("Correo") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(clave, { clave = it }, Modifier.fillMaxWidth(),
                    label = { Text(if (recuperar) "Nueva contraseña" else "Contraseña") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (recuperar) {
                    OutlinedTextField(codigo, { codigo = it }, Modifier.fillMaxWidth(), label = { Text("Código del correo") },
                        singleLine = true)
                    Button(onClick = { modelo.cambiarClave(correo, codigo, clave) }, enabled = habilitado) {
                        Text("Actualizar contraseña")
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { modelo.ingresar(correo, clave, familiar) }, enabled = habilitado) { Text("Ingresar") }
                        TextButton(onClick = { modelo.registrar(correo, clave, familiar) }, enabled = habilitado) { Text("Registrarme") }
                    }
                }
                TextButton(onClick = { recuperar = true; modelo.recuperar(correo) }, enabled = habilitado) {
                    Text(if (recuperar) "Reenviar recuperación" else "Olvidé mi contraseña")
                }
                if (recuperar) TextButton(onClick = { recuperar = false }) { Text("Volver al acceso") }
            }
        } else if (familiar) {
            item {
                OutlinedTextField(codigo, { codigo = it }, Modifier.fillMaxWidth(), label = { Text("Código de invitación") },
                    singleLine = true)
                Row {
                    Button(onClick = { modelo.vincular(codigo) }, enabled = habilitado) { Text("Vincular estudiante") }
                    TextButton(onClick = modelo::actualizarProgreso, enabled = habilitado) { Text("Actualizar") }
                }
                if (estado.progreso.isEmpty()) Text("Todavía no tienes estudiantes vinculados.")
            }
            items(estado.progreso) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(a.nombre, style = MaterialTheme.typography.titleMedium)
                        Text(a.curso)
                        Text("Actividades completadas: ${a.realizadas} de ${a.total}")
                    }
                }
            }
        } else {
            item {
                OutlinedTextField(busqueda, { busqueda = it }, Modifier.fillMaxWidth(), label = { Text("Buscar alumno o curso") },
                    singleLine = true)
                TextButton(onClick = modelo::actualizarInvitaciones, enabled = habilitado) { Text("Actualizar alumnos") }
                if (estado.alumnos.isEmpty()) Text("No hay alumnos disponibles para esta cuenta.")
                estado.codigo?.let { Text("Código de invitación: $it", style = MaterialTheme.typography.titleMedium) }
            }
            items(estado.alumnos.filter { a ->
                a.nombre.contains(busqueda, true) || a.curso.contains(busqueda, true) || a.docente.contains(busqueda, true)
            }, key = { it.id }) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(a.nombre, style = MaterialTheme.typography.titleMedium)
                        Text(listOf(a.curso, a.docente).filter(String::isNotBlank).joinToString(" · "))
                        if (a.retirado) Text("Alumno retirado")
                        if (a.vinculado) Text("Apoderado vinculado")
                        if (a.pendiente && !a.vinculado) Text("Invitación pendiente")
                        Row {
                            if (!a.retirado && !a.vinculado) TextButton(
                                onClick = { destinatario = ""; alumno = a }, enabled = habilitado
                            ) { Text("Generar código") }
                            if (a.vinculado || a.pendiente) TextButton(
                                onClick = { revocar = a }, enabled = habilitado
                            ) { Text("Revocar") }
                        }
                    }
                }
            }
        }
    }

    alumno?.let { seleccionado ->
        AlertDialog(
            onDismissRequest = { alumno = null },
            title = { Text("Invitar apoderado") },
            text = {
                OutlinedTextField(destinatario, { destinatario = it }, label = { Text("Correo del apoderado") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { alumno = null; modelo.invitar(seleccionado, destinatario) },
                    enabled = destinatario.isNotBlank()) { Text("Generar código") }
            },
            dismissButton = { TextButton(onClick = { alumno = null }) { Text("Cancelar") } }
        )
    }

    revocar?.let { seleccionado ->
        AlertDialog(
            onDismissRequest = { revocar = null },
            title = { Text("Revocar vínculo") },
            text = { Text("¿Quieres revocar el vínculo o la invitación de ${seleccionado.nombre}?") },
            confirmButton = {
                TextButton(onClick = { revocar = null; modelo.revocar(seleccionado) }) { Text("Revocar") }
            },
            dismissButton = { TextButton(onClick = { revocar = null }) { Text("Cancelar") } }
        )
    }
}
