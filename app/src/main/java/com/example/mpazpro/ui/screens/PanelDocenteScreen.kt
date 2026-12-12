package com.example.mpazpro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mpazpro.ui.theme.EncabezadoDocente
import com.example.mpazpro.ui.components.anchoFormulario
import com.example.mpazpro.model.DocenteSesion
import com.example.mpazpro.model.ConexionCurso
import com.example.mpazpro.data.local.CursoEntity
import com.example.mpazpro.data.repository.PropuestaVinculacionCursos
import com.example.mpazpro.ui.components.ImagenInteligente
import com.example.mpazpro.ui.viewmodel.CursosViewModel

@Composable
internal fun CursoEnLista(
    curso: CursoEntity,
    conexion: ConexionCurso?,
    habilitado: Boolean,
    onAbrir: () -> Unit
) {
    OutlinedButton(onClick = onAbrir, enabled = habilitado,
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(PropuestaVinculacionCursos.nombreVisible(curso.nombre))
            conexion?.let {
                Text(
                    when (it) {
                        ConexionCurso.CONECTANDO -> "Conectando…"
                        ConexionCurso.CONECTADO -> "Sincronizado"
                        ConexionCurso.SIN_CONEXION -> "Guardado · sin conexión"
                        ConexionCurso.REVISAR -> "Guardado en este dispositivo"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PanelDocenteContenido(
    docente: DocenteSesion,
    onCerrarSesion: () -> Unit,
    onAbrirCurso: (Long) -> Unit,
    onAbrirActividades: (Long, String) -> Unit,
    onAbrirPerfil: () -> Unit,
    onAbrirResultados: () -> Unit,
    fotoRuta: String? = null,
    modifier: Modifier = Modifier,
    cursosViewModel: CursosViewModel = viewModel(),
    correoCuenta: String? = null
) {
    val estado by cursosViewModel.uiState.collectAsStateWithLifecycle()
    val densidad = LocalDensity.current
    val anchoVentana = with(densidad) { LocalWindowInfo.current.containerSize.width.toDp() }
    val columnasMenu = if (anchoVentana < 460.dp || densidad.fontScale > 1.25f) 1 else 2

    var confirmarSeccion by rememberSaveable(docente.id) { mutableStateOf<Char?>(null) }
    confirmarSeccion?.let { seccion ->
        AlertDialog(
            onDismissRequest = { if (!estado.guardando) confirmarSeccion = null },
            title = { Text("¿Crear nuevo curso?") },
            text = { Text("Se creará 3.º Básico $seccion para tu cuenta. Necesitas conexión para confirmar la creación.") },
            confirmButton = {
                TextButton(onClick = { confirmarSeccion = null; cursosViewModel.crearCurso(seccion) },
                    enabled = !estado.guardando) { Text("Crear curso") }
            },
            dismissButton = { TextButton(onClick = { confirmarSeccion = null }, enabled = !estado.guardando) { Text("Cancelar") } }
        )
    }
    var cursoAnteriorId by rememberSaveable(docente.id) { mutableStateOf<Long?>(null) }
    var cursoServidorId by rememberSaveable(docente.id) { mutableStateOf<Long?>(null) }
    val cursoAnterior = estado.cursos.firstOrNull { it.id == cursoAnteriorId }
    val cursoServidor = estado.remotosSinVincular.firstOrNull { it.id == cursoServidorId }

    if (cursoAnterior != null && cursoServidorId == null) {
        AlertDialog(
            onDismissRequest = { cursoAnteriorId = null },
            title = { Text("Conectar ${PropuestaVinculacionCursos.nombreVisible(cursoAnterior.nombre)}") },
            text = {
                Column {
                    Text("Puedes crear este curso para tu cuenta. Sus estudiantes y actividades guardados se conservarán.")
                    if (PropuestaVinculacionCursos.seccion(cursoAnterior.nombre) in estado.seccionesPendientesDeAsociar) {
                        TextButton(enabled = !estado.guardando, onClick = {
                            val id = cursoAnterior.id
                            cursoAnteriorId = null
                            cursosViewModel.conciliarPendiente(id)
                        }) { Text("Confirmar creación pendiente con este curso") }
                    }
                    if (estado.remotosSinVincular.isNotEmpty()) {
                        Text("También puedes elegir uno de tus cursos que necesita asociación:")
                        estado.remotosSinVincular.forEach { remoto ->
                            TextButton(onClick = { cursoServidorId = remoto.id }) {
                                Text(PropuestaVinculacionCursos.nombreVisible(remoto.nombre))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !estado.guardando && PropuestaVinculacionCursos.seccion(cursoAnterior.nombre) !in estado.seccionesPendientesDeAsociar,
                    onClick = {
                        val id = cursoAnterior.id
                        cursoAnteriorId = null
                        cursosViewModel.crearDesdeAnterior(id)
                    }
                ) { Text("Crear en el servidor") }
            },
            dismissButton = { TextButton(onClick = { cursoAnteriorId = null }) { Text("Cancelar") } }
        )
    }
    if (cursoAnterior != null && cursoServidor != null) {
        AlertDialog(
            onDismissRequest = { cursoServidorId = null },
            title = { Text("¿Asociar este curso?") },
            text = {
                Text("Asociarás ${PropuestaVinculacionCursos.nombreVisible(cursoAnterior.nombre)} con ${PropuestaVinculacionCursos.nombreVisible(cursoServidor.nombre)} de tu cuenta. Se conservarán los datos guardados.")
            },
            confirmButton = {
                TextButton(enabled = !estado.guardando, onClick = {
                    val localId = cursoAnterior.id
                    val remotoId = cursoServidor.id
                    cursoAnteriorId = null
                    cursoServidorId = null
                    cursosViewModel.asociarExistente(localId, remotoId)
                }) { Text("Asociar curso") }
            },
            dismissButton = { TextButton(onClick = { cursoServidorId = null }) { Text("Volver") } }
        )
    }
    var accion by rememberSaveable(docente.id) {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(docente.id) {
        cursosViewModel.cargarCursos(docente.id)
    }
    ActualizacionAutomatica(docente.id) { cursosViewModel.actualizarAutomaticamente() }
    LaunchedEffect(accion) {
        if (accion != null) cursosViewModel.revisarConexiones()
    }

    // Selección y creación de cursos.
    if (accion != null) {
        AlertDialog(
            onDismissRequest = {
                if (!estado.guardando) {
                    accion = null
                }
            },

            title = {
                Text(
                    text = when (accion) {
                        "actividades" -> "Actividades · elige un curso"
                        "estudiantes" -> "Agregar estudiantes"
                        else -> "Mis cursos"
                    }
                )
            },

            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (estado.cargando) {
                        item {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    items(
                        items = estado.cursos,
                        key = { it.id }
                    ) { curso ->
                        Column {
                            CursoEnLista(
                                curso = curso,
                                conexion = estado.conexiones[curso.id],
                                habilitado = !estado.guardando,
                                onAbrir = {
                                    val elegida = accion
                                    accion = null
                                    if (elegida == "actividades") onAbrirActividades(curso.id, "actividades")
                                    else onAbrirCurso(curso.id)
                                }
                            )
                            if (curso.id !in estado.localesVinculados) {
                                TextButton(enabled = !estado.guardando, onClick = {
                                    accion = null
                                    cursoAnteriorId = curso.id
                                }) { Text("Conectar este curso") }
                            }
                        }
                    }

                    if (
                        !estado.cargando &&
                        estado.cursos.isEmpty()
                    ) {
                        item {
                            Text(
                                "Crea tu primer curso para comenzar."
                            )
                        }
                    }

                    if (estado.requiereRevisionGlobal || estado.conexiones.values.any {
                            it == ConexionCurso.SIN_CONEXION || it == ConexionCurso.REVISAR
                        }) {
                        item {
                            if (estado.requiereRevisionGlobal || estado.conexiones.values.any { it == ConexionCurso.REVISAR }) {
                                Text("Hay cursos que necesitan revisión de sus nombres o conexiones.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = cursosViewModel::revisarConexiones, enabled = !estado.guardando) {
                                Text("Reintentar conexión")
                            }
                        }
                    }

                    item {
                        val siguiente = PropuestaVinculacionCursos.siguiente(
                            estado.cursos.map { it.nombre }, estado.seccionesOcupadasEnServidor
                        )
                        Button(
                            onClick = { confirmarSeccion = siguiente },
                            enabled = !estado.cargando && !estado.guardando && siguiente != null,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (estado.guardando) "Guardando…" else "Crear nuevo curso") }
                        if (!estado.cargando && siguiente == null) {
                            Text("No se puede determinar el siguiente curso. Revisa los nombres y secciones existentes.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    estado.mensaje?.let { mensaje ->
                        item {
                            Text(mensaje)
                        }
                    }
                }
            },

            confirmButton = {
                TextButton(
                    onClick = {
                        accion = null
                    },
                    enabled = !estado.guardando
                ) {
                    Text("Cerrar")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .testTag("panelDocenteLista")
            .fillMaxSize().anchoFormulario()
            .imePadding(),

        contentPadding = PaddingValues(
            horizontal = 24.dp,
            vertical = 24.dp
        ),

        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Marca y acceso al perfil.
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),

                horizontalArrangement =
                    Arrangement.spacedBy(12.dp),

                verticalAlignment =
                    Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),

                    color =
                        MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        painter = painterResource(
                            android.R.drawable.ic_menu_agenda
                        ),

                        contentDescription = null,

                        tint =
                            MaterialTheme.colorScheme.onPrimaryContainer,

                        modifier = Modifier
                            .padding(12.dp)
                            .size(24.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "MPAZ PRO 3.º",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        text = "Espacio docente",

                        style = MaterialTheme.typography.bodySmall,

                        color =
                            MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    onClick = onAbrirPerfil,

                    shape = CircleShape,

                    color =
                        MaterialTheme.colorScheme.primaryContainer,

                    modifier = Modifier.size(52.dp)
                ) {
                    ImagenInteligente(
                        ruta = fotoRuta,

                        descripcion = "Abrir mi perfil",

                        modifier = Modifier.size(52.dp)
                    )
                }
            }
        }

        // Saludo.
        item {
            EncabezadoDocente(
                titulo = "Hola, ${docente.nombre.trim().substringBefore(' ')}",
                detalle = "Tu dedicación abre nuevas oportunidades. Acompañemos cada aprendizaje."
            )
        }

        if (correoCuenta != null) {
            item { Text("Cuenta: $correoCuenta", style = MaterialTheme.typography.bodySmall) }
        }

        // Resumen del espacio docente.
        item {
            Surface(
                color =
                    MaterialTheme.colorScheme.surfaceVariant,

                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = if (estado.cargando) {
                        "Cargando tus cursos…"
                    } else {
                        "${estado.cursos.size} cursos a tu cargo · " +
                            "4 asignaturas"
                    },

                    modifier = Modifier.padding(
                        horizontal = 16.dp,
                        vertical = 12.dp
                    ),

                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        // Opción unificada: Actividades.
        item {
            Card(
                onClick = {
                    accion = "actividades"
                },

                modifier = Modifier.fillMaxWidth(),

                shape = RoundedCornerShape(22.dp),

                colors = CardDefaults.cardColors(
                    containerColor =
                        MaterialTheme.colorScheme.primary,

                    contentColor =
                        MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),

                    verticalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            android.R.drawable.ic_menu_edit
                        ),

                        contentDescription = null,

                        modifier = Modifier.size(32.dp)
                    )

                    Text(
                        text = "Actividades",

                        style =
                            MaterialTheme.typography.headlineSmall
                    )

                    Text(
                        text = "Consulta las actividades de tus cursos " +
                            "y crea nuevas propuestas."
                    )

                    Text(
                        text = "Elegir curso →",

                        style =
                            MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        item {
            Text(
                text = "Tu aula",
                style = MaterialTheme.typography.titleLarge
            )
        }

        // Estudiantes y cursos.
        item {
            FlowRow(
                maxItemsInEachRow = columnasMenu,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TarjetaMenuDocente(
                    titulo = "Agregar estudiantes",

                    detalle = "Incorpora niños a tu curso",

                    icono = android.R.drawable.ic_menu_add,

                    fondo =
                        MaterialTheme.colorScheme.primaryContainer,

                    texto =
                        MaterialTheme.colorScheme.onPrimaryContainer,

                    modifier = Modifier.weight(1f),

                    onClick = {
                        accion = "estudiantes"
                    }
                )

                TarjetaMenuDocente(
                    titulo = "Mis cursos",

                    detalle = "Organiza tus grupos",

                    icono = android.R.drawable.ic_menu_agenda,

                    fondo =
                        MaterialTheme.colorScheme.secondaryContainer,

                    texto =
                        MaterialTheme.colorScheme.onSecondaryContainer,

                    modifier = Modifier.weight(1f),

                    onClick = {
                        accion = "cursos"
                    }
                )
            }
        }

        // Resultados y perfil.
        item {
            FlowRow(
                maxItemsInEachRow = columnasMenu,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TarjetaMenuDocente(
                    titulo = "Ver resultados",

                    detalle = "Avances y estrellas",

                    icono =
                        android.R.drawable.ic_menu_sort_by_size,

                    fondo =
                        MaterialTheme.colorScheme.tertiaryContainer,

                    texto =
                        MaterialTheme.colorScheme.onTertiaryContainer,

                    modifier = Modifier.weight(1f),

                    onClick = onAbrirResultados
                )

                TarjetaMenuDocente(
                    titulo = "Mi perfil",

                    detalle = "Tus datos y fotografía",

                    icono =
                        android.R.drawable.ic_menu_myplaces,

                    fondo =
                        MaterialTheme.colorScheme.surfaceVariant,

                    texto =
                        MaterialTheme.colorScheme.onSurfaceVariant,

                    modifier = Modifier.weight(1f),

                    onClick = onAbrirPerfil
                )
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
                Text(mensaje)
            }
        }

        item {
            OutlinedButton(
                onClick = onCerrarSesion,

                enabled = !estado.guardando,

                modifier = Modifier.fillMaxWidth(),

                shape = RoundedCornerShape(18.dp),

                contentPadding = PaddingValues(16.dp)
            ) {
                Text("Cerrar sesión")
            }
        }
    }
}

@Composable
private fun TarjetaMenuDocente(
    titulo: String,
    detalle: String,
    icono: Int,
    fondo: Color,
    texto: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,

        modifier = modifier.heightIn(min = 156.dp),

        shape = RoundedCornerShape(20.dp),

        colors = CardDefaults.cardColors(
            containerColor = fondo,
            contentColor = texto
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),

            verticalArrangement =
                Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                painter = painterResource(icono),

                contentDescription = null,

                modifier = Modifier.size(30.dp)
            )

            Text(
                text = titulo,
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = detalle,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
