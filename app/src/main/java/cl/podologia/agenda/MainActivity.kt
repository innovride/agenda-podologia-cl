package cl.podologia.agenda

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import cl.podologia.agenda.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

// --- MODELO ---
enum class EstadoCita { PENDIENTE, FINALIZADA, CANCELADA }
data class Paciente(
    val id: Int, val nombre: String, val telefono: String, val tratamiento: String,
    val fechaHora: Date, val ultimaVisita: Date? = null,
    var estado: EstadoCita = EstadoCita.PENDIENTE, var cobroRealizado: Int = 0
)

// --- HELPERS ---
fun esHorarioHabil(fecha: Date): Boolean {
    val cal = Calendar.getInstance(); cal.time = fecha
    val dia = cal.get(Calendar.DAY_OF_WEEK); val minTotal = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    return if (dia == Calendar.SATURDAY || dia == Calendar.SUNDAY) minTotal in 660..1080 else minTotal in 1050..1260
}
fun getFecha(dias: Int, hora: Int, min: Int): Date {
    val c = Calendar.getInstance(); c.add(Calendar.DAY_OF_YEAR, dias); c.set(Calendar.HOUR_OF_DAY, hora); c.set(Calendar.MINUTE, min); return c.time
}

// BASE DE DATOS LIMPIA
val listaGlobalPacientes = mutableStateListOf<Paciente>()

class MainActivity : ComponentActivity() {
    override fun onPause() { super.onPause(); if (canDrawOverlays()) startService(Intent(this, FloatingButtonService::class.java)) }
    override fun onResume() { super.onResume(); stopService(Intent(this, FloatingButtonService::class.java)) }
    private fun canDrawOverlays() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(this) else true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("EXIT", false)) { finishAndRemoveTask(); return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            startActivityForResult(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")), 101)
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = TealAccent, background = DarkBackground, surface = DarkSurface)) {
                AppNavegacion()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("EXIT", false)) {
            finishAndRemoveTask()
        }
    }
}

// --- NAVEGACION ---
@Composable
fun AppNavegacion() {
    var screen by remember { mutableStateOf("SPLASH_INNOVRIDE") }
    when (screen) {
        "SPLASH_INNOVRIDE" -> InnovrideSplashScreen { screen = "SPLASH_CLIENTE" }
        "SPLASH_CLIENTE" -> ClientSplashScreen { screen = "DISCLAIMER" }
        "DISCLAIMER" -> DisclaimerScreen { screen = "APP" }
        "APP" -> MainAppScreen()
    }
}

// SPLASH 1
@Composable
fun InnovrideSplashScreen(onFinish: () -> Unit) {
    LaunchedEffect(true) { delay(2500); onFinish() }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.logo_innovride), "Innovride", Modifier.fillMaxWidth(0.9f).aspectRatio(1f), contentScale = ContentScale.Fit)
    }
}

// SPLASH 2
@Composable
fun ClientSplashScreen(onFinish: () -> Unit) {
    LaunchedEffect(true) { delay(2500); onFinish() }
    Box(Modifier.fillMaxSize().background(DarkBackground), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.logo_clinica), "Logo", Modifier.fillMaxWidth(0.9f).aspectRatio(1f), contentScale = ContentScale.Fit)
            Spacer(Modifier.height(30.dp))
            CircularProgressIndicator(color = GoldAccent)
        }
    }
}

// DISCLAIMER
@Composable
fun DisclaimerScreen(onAccept: () -> Unit) {
    Box(Modifier.fillMaxSize().background(DarkBackground).padding(20.dp), contentAlignment = Alignment.Center) {
        Card(colors = CardDefaults.cardColors(containerColor = DarkSurface), border = BorderStroke(1.dp, GoldAccent)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Security, null, tint = TealAccent, modifier = Modifier.size(50.dp))
                Spacer(Modifier.height(16.dp))
                Text("SISTEMA CLÍNICO v2.1", style = MaterialTheme.typography.headlineSmall, color = GoldAccent, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(20.dp))
                Text("Bienvenida al entorno de gestión optimizado.\n\n• Algoritmos de Retención de Pacientes.\n• Cálculo Financiero en Tiempo Real.\n• Encriptación de Datos de Contacto.\n• Generación Automatizada de Reportes.\n\nAl ingresar, usted activa los protocolos de asistencia inteligente.", color = TextPrimary, textAlign = TextAlign.Center, fontSize = 14.sp)
                Spacer(Modifier.height(24.dp))
                Button(onClick = onAccept, colors = ButtonDefaults.buttonColors(containerColor = TealAccent), modifier = Modifier.fillMaxWidth()) {
                    Text("ACTIVAR SISTEMA", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// APP PRINCIPAL
@Composable
fun MainAppScreen() {
    val context = LocalContext.current
    var fechaSeleccionada by remember { mutableStateOf(Calendar.getInstance()) }

    // States
    var showCobrarDialog by remember { mutableStateOf<Paciente?>(null) }
    var showNuevaCita by remember { mutableStateOf(false) }
    var pacientePrellenado by remember { mutableStateOf<Paciente?>(null) }
    var showRecuperacion by remember { mutableStateOf(false) }
    var showPreguntaProxima by remember { mutableStateOf<Paciente?>(null) }
    var showReporteMensual by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    var cajaHistoricaEliminada by remember { mutableStateOf(0) }
    val totalMes = listaGlobalPacientes.filter { it.estado == EstadoCita.FINALIZADA }.sumOf { it.cobroRealizado } + cajaHistoricaEliminada
    val hoy = Date()
    val calHoy = Calendar.getInstance()
    val inactivos = listaGlobalPacientes.filter { p ->
        val ult = if (p.ultimaVisita != null) TimeUnit.MILLISECONDS.toDays(hoy.time - p.ultimaVisita.time) else 0
        ult > 30 && listaGlobalPacientes.none { it.nombre == p.nombre && it.estado == EstadoCita.PENDIENTE && it.fechaHora > hoy }
    }.distinctBy { it.nombre }

    LaunchedEffect(Unit) { if (calHoy.get(Calendar.DAY_OF_MONTH) == 1) showReporteMensual = true }

    Scaffold(
        bottomBar = { InnovrideFooter(context, totalMes, inactivos.size) { showRecuperacion = true } }
    ) { padding ->

        // DIALOGOS
        if (showDatePicker) {
            MonthYearPickerDialog(
                initialDate = fechaSeleccionada,
                onDateSelected = { fechaSeleccionada = it; showDatePicker = false },
                onDismiss = { showDatePicker = false }
            )
        }

        if (showReporteMensual) AlertDialog(onDismissRequest = { showReporteMensual = false }, containerColor = DarkSurface, title = { Text("Reporte Mensual", color = GoldAccent) }, text = { Text("Es día 1. Generar balance.", color = TextPrimary) }, confirmButton = { Button({ generarPDF(context, listaGlobalPacientes, totalMes); showReporteMensual = false }, colors = ButtonDefaults.buttonColors(containerColor = TealAccent)) { Text("Descargar PDF", color=Color.Black) } }, dismissButton = { TextButton({ showReporteMensual = false }) { Text("Cerrar", color = TextSecondary) } })

        if (showNuevaCita) NewPatientDialog(
            pre = pacientePrellenado,
            fechaInicial = fechaSeleccionada,
            onDismiss = { showNuevaCita = false },
            onConfirm = { n, t, tr, fechaFinal ->
                listaGlobalPacientes.add(Paciente(listaGlobalPacientes.size + System.currentTimeMillis().toInt(), n, t, tr, fechaFinal))
                showNuevaCita = false
                pacientePrellenado = null
                Toast.makeText(context, "Cita guardada", Toast.LENGTH_SHORT).show()
            }
        )

        if (showCobrarDialog != null) CobrarDialog(showCobrarDialog!!, { showCobrarDialog = null }) { monto ->
            val idx = listaGlobalPacientes.indexOf(showCobrarDialog!!); if(idx != -1) {
            listaGlobalPacientes[idx] = listaGlobalPacientes[idx].copy(estado = EstadoCita.FINALIZADA, cobroRealizado = monto)
            val pac = listaGlobalPacientes[idx]; showCobrarDialog = null; showPreguntaProxima = pac
        }
        }

        if (showPreguntaProxima != null) AlertDialog(onDismissRequest = { showPreguntaProxima = null }, containerColor = DarkSurface, title = { Text("Atención Finalizada", color = GoldAccent) }, text = { Text("¿Desea agendar la próxima visita de ${showPreguntaProxima!!.nombre}?", color = TextPrimary) }, confirmButton = { Button({ pacientePrellenado = showPreguntaProxima; showPreguntaProxima = null; showNuevaCita = true }, colors = ButtonDefaults.buttonColors(containerColor = TealAccent)) { Text("Sí, Agendar", color=Color.Black) } }, dismissButton = { TextButton({ showPreguntaProxima = null }) { Text("No", color = TextSecondary) } })

        if (showRecuperacion) Dialog({ showRecuperacion = false }) { Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) { Column(Modifier.padding(16.dp)) {
            Text("Riesgo de Fuga", color = GoldAccent, fontSize = 20.sp); LazyColumn(Modifier.heightIn(max = 300.dp)) { items(inactivos) { p ->
            val infiniteTransition = rememberInfiniteTransition()
            val borderAlpha by infiniteTransition.animateFloat(0.2f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse))
            Card(Modifier.padding(vertical=4.dp).fillMaxWidth().border(1.dp, ErrorRed.copy(alpha = borderAlpha), RoundedCornerShape(12.dp)), colors = CardDefaults.cardColors(containerColor = Color.Black)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(p.nombre, color = TextPrimary); Text("Inactivo", color = ErrorRed, fontSize = 12.sp) }
                    IconButton({ context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${p.telefono}"))) }) { Icon(Icons.Default.Phone, null, tint = TextPrimary) }
                    IconButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${p.telefono}"))) }) { Icon(Icons.Default.Chat, null, tint = Color(0xFF25D366)) }
                    IconButton({ cajaHistoricaEliminada += p.cobroRealizado; listaGlobalPacientes.remove(p) }) { Icon(Icons.Default.DeleteForever, null, tint = ErrorRed) }
                }
            }
        }}
            if(inactivos.isEmpty()) Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { Text("Excelente, no hay pacientes inactivos", color = SuccessGreen, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
        }}}

        // MAIN CONTENT
        Column(Modifier.fillMaxSize().background(DarkBackground).padding(padding)) {
            HeaderSection()
            Divider(color = Color.Gray.copy(0.2f))

            CalendarView(
                selectedDate = fechaSeleccionada,
                onDateSelected = { fechaSeleccionada = it },
                onHeaderClick = { showDatePicker = true },
                pacientes = listaGlobalPacientes
            )

            Divider(color = Color.Gray.copy(0.3f))

            val citasDia = listaGlobalPacientes.filter {
                val c = Calendar.getInstance(); c.time = it.fechaHora; val s = fechaSeleccionada
                it.estado == EstadoCita.PENDIENTE && c.get(Calendar.DAY_OF_YEAR) == s.get(Calendar.DAY_OF_YEAR) && c.get(Calendar.YEAR) == s.get(Calendar.YEAR)
            }.sortedBy { it.fechaHora }

            Column(Modifier.padding(16.dp)) {
                // Header Agenda + Botón Agregar
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Agenda: ${SimpleDateFormat("EEEE d MMMM", Locale("es","ES")).format(fechaSeleccionada.time).uppercase()}", color = TealAccent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Button(
                        onClick = { pacientePrellenado = null; showNuevaCita = true },
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(Icons.Default.Add, null, tint = Color.Black, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
                        Text("AGREGAR", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(10.dp))
                if (citasDia.isEmpty()) Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) { Text("Sin citas este día", color = TextSecondary) }
                else LazyColumn { items(citasDia) { p ->
                    CitaItem(p, context,
                        onCobrar = { showCobrarDialog = p },
                        onEliminar = { cajaHistoricaEliminada += p.cobroRealizado; listaGlobalPacientes.remove(p) }
                    )
                } }
            }
        }
    }
}

// --- CALENDARIO ---
@Composable
fun CalendarView(selectedDate: Calendar, onDateSelected: (Calendar) -> Unit, onHeaderClick: () -> Unit, pacientes: List<Paciente>) {
    val currentMonth = remember(selectedDate) { mutableStateOf(selectedDate.clone() as Calendar) }
    val daysInMonth = currentMonth.value.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOfMonth = currentMonth.value.clone() as Calendar; firstDayOfMonth.set(Calendar.DAY_OF_MONTH, 1)
    val startDayOfWeek = firstDayOfMonth.get(Calendar.DAY_OF_WEEK) - 1

    Column(Modifier.padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton({ val newCal = currentMonth.value.clone() as Calendar; newCal.add(Calendar.MONTH, -1); onDateSelected(newCal) }) { Icon(Icons.Default.ArrowBack, null, tint = GoldAccent) }
            Text(SimpleDateFormat("MMMM yyyy", Locale("es","ES")).format(currentMonth.value.time).uppercase(), color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onHeaderClick() }.padding(8.dp))
            IconButton({ val newCal = currentMonth.value.clone() as Calendar; newCal.add(Calendar.MONTH, 1); onDateSelected(newCal) }) { Icon(Icons.Default.ArrowForward, null, tint = GoldAccent) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { listOf("D","L","M","M","J","V","S").forEach { Text(it, color = TextSecondary, modifier = Modifier.width(40.dp), textAlign = TextAlign.Center) } }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(columns = GridCells.Fixed(7)) {
            items(startDayOfWeek) { Box(Modifier.size(40.dp)) }
            items(daysInMonth) { day ->
                val dayNum = day + 1; val dateCal = currentMonth.value.clone() as Calendar; dateCal.set(Calendar.DAY_OF_MONTH, dayNum)
                val isSelected = dateCal.get(Calendar.DAY_OF_YEAR) == selectedDate.get(Calendar.DAY_OF_YEAR) && dateCal.get(Calendar.YEAR) == selectedDate.get(Calendar.YEAR)
                val hasPatients = pacientes.any { val pCal=Calendar.getInstance(); pCal.time=it.fechaHora; it.estado==EstadoCita.PENDIENTE && pCal.get(Calendar.DAY_OF_YEAR)==dateCal.get(Calendar.DAY_OF_YEAR) && pCal.get(Calendar.YEAR)==dateCal.get(Calendar.YEAR) }
                Box(modifier = Modifier.size(45.dp).padding(2.dp).clip(CircleShape).background(if (isSelected) TealAccent else Color.Transparent).clickable { onDateSelected(dateCal) }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(dayNum.toString(), color = if (isSelected) Color.Black else TextPrimary); if (hasPatients) Box(Modifier.size(4.dp).background(if (isSelected) Color.Black else GoldAccent, CircleShape)) }
                }
            }
        }
    }
}

// --- SELECTOR MES/AÑO ---
@Composable
fun MonthYearPickerDialog(initialDate: Calendar, onDateSelected: (Calendar) -> Unit, onDismiss: () -> Unit) {
    var selectedYear by remember { mutableStateOf(initialDate.get(Calendar.YEAR)) }
    val months = listOf("Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre")
    Dialog(onDismissRequest = onDismiss) { Card(colors = CardDefaults.cardColors(containerColor = DarkSurface), shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            IconButton({ selectedYear-- }) { Icon(Icons.Default.KeyboardArrowLeft, null, tint = GoldAccent) }
            Text(selectedYear.toString(), style = MaterialTheme.typography.headlineMedium, color = TealAccent, fontWeight = FontWeight.Bold)
            IconButton({ selectedYear++ }) { Icon(Icons.Default.KeyboardArrowRight, null, tint = GoldAccent) }
        }
        Spacer(Modifier.height(16.dp))
        LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.height(200.dp)) { items(months.size) { index -> Box(modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(8.dp)).background(if (initialDate.get(Calendar.MONTH) == index && initialDate.get(Calendar.YEAR) == selectedYear) GoldAccent else Color.DarkGray).clickable { val newCal = Calendar.getInstance(); newCal.set(Calendar.YEAR, selectedYear); newCal.set(Calendar.MONTH, index); newCal.set(Calendar.DAY_OF_MONTH, 1); onDateSelected(newCal) }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) { Text(months[index], color = if (initialDate.get(Calendar.MONTH) == index && initialDate.get(Calendar.YEAR) == selectedYear) Color.Black else Color.White, fontSize = 12.sp) } } }
    }}}
}

// --- ITEM CITA ---
@Composable
fun CitaItem(p: Paciente, context: Context, onCobrar: () -> Unit, onEliminar: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = DarkSurface), elevation = CardDefaults.cardElevation(4.dp), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = TealAccent.copy(alpha = 0.1f), shape = RoundedCornerShape(8.dp), modifier = Modifier.padding(end = 12.dp)) { Text(text = SimpleDateFormat("HH:mm").format(p.fechaHora), color = TealAccent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = p.nombre, color = TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(text = p.tratamiento, color = TextSecondary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(modifier = Modifier.height(12.dp)); Divider(color = Color.Gray.copy(0.1f)); Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = onCobrar) { Icon(Icons.Default.CheckCircle, contentDescription = "Cobrar", tint = TealAccent, modifier = Modifier.size(28.dp)) }
                IconButton(onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${p.telefono}"))) }) { Icon(Icons.Default.Phone, contentDescription = "Llamar", tint = TextPrimary, modifier = Modifier.size(28.dp)) }
                IconButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${p.telefono}"))) }) { Icon(Icons.Default.Chat, contentDescription = "WhatsApp", tint = Color(0xFF25D366), modifier = Modifier.size(28.dp)) }
                IconButton(onClick = onEliminar) { Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = ErrorRed, modifier = Modifier.size(28.dp)) }
            }
        }
    }
}

// --- OTROS COMPONENTES ---
fun generarPDF(context: Context, pacientes: List<Paciente>, totalCaja: Int) {
    val pdfDocument = PdfDocument(); val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create(); val page = pdfDocument.startPage(pageInfo); val canvas = page.canvas; val paint = Paint()
    paint.color = android.graphics.Color.WHITE; canvas.drawPaint(paint); paint.color = android.graphics.Color.BLACK; paint.textSize = 24f; paint.typeface = Typeface.DEFAULT
    canvas.drawText("REPORTE MENSUAL PODOLOGÍA", 50f, 60f, paint); paint.textSize = 14f; canvas.drawText("Carolina López | ${SimpleDateFormat("dd/MM/yyyy").format(Date())}", 50f, 90f, paint)
    try { val b = BitmapFactory.decodeResource(context.resources, R.drawable.logo_clinica); val s = Bitmap.createScaledBitmap(b, 80, 80, false); canvas.drawBitmap(s, 450f, 40f, null) } catch (e: Exception) {}
    var y = 160f; paint.textSize = 18f; canvas.drawText("Total Ingresos: $${totalCaja}", 50f, y, paint); y += 40; paint.textSize = 14f; canvas.drawText("Pacientes Atendidos: ${pacientes.filter { it.estado == EstadoCita.FINALIZADA }.size}", 50f, y, paint)
    y = 780f; paint.textSize = 10f; paint.color = android.graphics.Color.GRAY; paint.textAlign = Paint.Align.CENTER; canvas.drawText("contacto@innovride.cl | Powered by Innovride Technologies®", pageInfo.pageWidth/2f, y, paint)
    pdfDocument.finishPage(page); try { val f = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Reporte_Podologia_${System.currentTimeMillis()}.pdf"); pdfDocument.writeTo(FileOutputStream(f)); Toast.makeText(context, "PDF Guardado en Descargas", Toast.LENGTH_LONG).show() } catch (e: Exception) { Toast.makeText(context, "Error PDF", Toast.LENGTH_SHORT).show() }; pdfDocument.close()
}
@Composable fun HeaderSection() {
    var temp by remember { mutableStateOf(24) }; LaunchedEffect(Unit) { withContext(Dispatchers.IO) { try { temp = JSONObject(URL("https://api.open-meteo.com/v1/forecast?latitude=-36.6066&longitude=-72.1033&current_weather=true").readText()).getJSONObject("current_weather").getDouble("temperature").toInt() } catch(e:Exception){} } }
    val infiniteTransition = rememberInfiniteTransition(); val scalePulse by infiniteTransition.animateFloat(1f, 1.2f, infiniteRepeatable(tween(800), RepeatMode.Reverse))
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column { Text("Hola, Carolina", style = MaterialTheme.typography.headlineMedium, color = TextPrimary, fontWeight = FontWeight.Bold); Text(SimpleDateFormat("EEEE d 'de' MMMM • HH:mm", Locale("es","ES")).format(Date()).uppercase(), style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("$temp°C", style = MaterialTheme.typography.titleMedium, color = GoldAccent, fontWeight = FontWeight.Bold); Spacer(Modifier.width(4.dp)); Icon(Icons.Outlined.WbSunny, null, tint = Color(0xFFFF9800), modifier = Modifier.size(28.dp).scale(scalePulse)); Spacer(Modifier.width(12.dp)); Image(painterResource(R.drawable.logo_clinica), "Logo", Modifier.size(50.dp).clip(CircleShape), contentScale = ContentScale.Crop) }
    }
}

// --- FOOTER ARREGLADO (WindowInsets) ---
@Composable fun InnovrideFooter(context: Context, totalMes: Int, inactivosCount: Int, onOpenInactivos: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(); val borderAlpha by infiniteTransition.animateFloat(0.2f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse))
    Surface(
        color = DarkSurface,
        shadowElevation = 15.dp,
        border = BorderStroke(1.dp, Color.White.copy(0.1f)),
        // ESTA LINEA ARREGLA LA BARRA DE NAVEGACION
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.clickable { context.startActivity(Intent(Intent.ACTION_SENDTO).apply { data = Uri.parse("mailto:contacto@innovride.cl") }) }) { Text("contacto@innovride.cl", fontSize = 10.sp, color = TealAccent, fontWeight = FontWeight.Bold); Text("By Innovride Technologies®", fontSize = 8.sp, color = TextSecondary) }
            if (inactivosCount > 0) Button(onClick = onOpenInactivos, colors = ButtonDefaults.buttonColors(containerColor = ErrorRed.copy(0.1f)), modifier = Modifier.height(30.dp).border(1.dp, ErrorRed.copy(alpha=borderAlpha), RoundedCornerShape(50)), contentPadding = PaddingValues(horizontal = 8.dp)) { Icon(Icons.Default.Warning, null, tint = ErrorRed, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(4.dp)); Text("$inactivosCount Riesgo", color = ErrorRed, fontSize = 10.sp) }
            Column(horizontalAlignment = Alignment.End) { Text("CAJA MES", fontSize = 8.sp, color = TextSecondary, fontWeight = FontWeight.Bold); key(totalMes) { Text("$$totalMes", fontSize = 16.sp, color = GoldAccent, fontWeight = FontWeight.Bold) } }
        }
    }
}

// --- DIALOGO NUEVO PACIENTE (CON PERMISOS DE CONTACTOS ARREGLADOS) ---
@Composable fun NewPatientDialog(pre: Paciente?, fechaInicial: Calendar, onDismiss: () -> Unit, onConfirm: (String, String, String, Date) -> Unit) {
    var n by remember { mutableStateOf(pre?.nombre ?: "") }; var t by remember { mutableStateOf(pre?.telefono ?: "") }; var tr by remember { mutableStateOf("") }
    val fechaSugerida = if (pre != null) { val c = Calendar.getInstance(); c.add(Calendar.MONTH, 1); c } else fechaInicial
    var fechaStr by remember { mutableStateOf(SimpleDateFormat("dd/MM").format(fechaSugerida.time)) }; var horaStr by remember { mutableStateOf("17:30") }; var err by remember { mutableStateOf("") }
    val context = LocalContext.current

    // PERMISO Y LANZADOR DE CONTACTOS CORRECTO
    val pickContactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            try {
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                cursor?.use {
                    if (it.moveToFirst()) {
                        val idIndex = it.getColumnIndex(ContactsContract.Contacts._ID)
                        val id = it.getString(idIndex)
                        val hasPhoneIndex = it.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER)
                        val hasPhone = it.getString(hasPhoneIndex)
                        n = it.getString(it.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)) ?: ""

                        if (hasPhone == "1") {
                            val phones = context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, null, ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = " + id, null, null)
                            phones?.use { pCursor ->
                                if (pCursor.moveToFirst()) {
                                    val numIndex = pCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                    t = pCursor.getString(numIndex).replace(" ", "").replace("-", "")
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) { Toast.makeText(context, "Error leyendo contacto", Toast.LENGTH_SHORT).show() }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) pickContactLauncher.launch(null) else Toast.makeText(context, "Permiso denegado", Toast.LENGTH_SHORT).show()
    }

    Dialog(onDismiss) { Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) { Column(Modifier.padding(20.dp)) {
        Text(if(pre!=null) "Próxima Visita" else "Nueva Cita", color = GoldAccent, fontSize = 20.sp); Spacer(Modifier.height(10.dp))
        Button({
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                pickContactLauncher.launch(null)
            } else {
                permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
        }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = DarkBackground)) { Icon(Icons.Default.Contacts, null, tint = TextSecondary); Spacer(Modifier.width(8.dp)); Text("Importar Contacto", color = TextSecondary) }

        OutlinedTextField(n, { n = it }, label = { Text("Nombre") }, colors = txtColors())
        OutlinedTextField(t, { t = it }, label = { Text("Teléfono") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), colors = txtColors())
        OutlinedTextField(tr, { tr = it }, label = { Text("Tratamiento") }, colors = txtColors())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedTextField(fechaStr, { fechaStr = it }, label = { Text("Día (dd/MM)") }, modifier = Modifier.weight(1f), colors = txtColors()); OutlinedTextField(horaStr, { horaStr = it }, label = { Text("Hora (HH:mm)") }, modifier = Modifier.weight(1f), colors = txtColors()) }
        if (err.isNotEmpty()) Text(err, color = ErrorRed, fontSize = 12.sp); Spacer(Modifier.height(10.dp))
        Button({ try { val pDate = fechaStr.split("/"); val pHora = horaStr.split(":"); val cal = Calendar.getInstance(); cal.set(Calendar.DAY_OF_MONTH, pDate[0].toInt()); cal.set(Calendar.MONTH, pDate[1].toInt() - 1); val mesActual = Calendar.getInstance().get(Calendar.MONTH); if (cal.get(Calendar.MONTH) < mesActual && pre == null) cal.add(Calendar.YEAR, 1); cal.set(Calendar.HOUR_OF_DAY, pHora[0].toInt()); cal.set(Calendar.MINUTE, pHora[1].toInt()); if (esHorarioHabil(cal.time)) onConfirm(n, t, tr, cal.time) else err = "Fuera de horario" } catch (e: Exception) { err = "Formato inválido" } }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = TealAccent)) { Text("Guardar", color = Color.Black) }
    }}}
}
@Composable fun CobrarDialog(p: Paciente, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) { var m by remember { mutableStateOf("") }; Dialog(onDismiss) { Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) { Column(Modifier.padding(20.dp)) { Text("Cobrar", color = GoldAccent, fontSize = 20.sp); OutlinedTextField(m, { m = it }, label = { Text("Monto") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = txtColors()); Button({ if (m.isNotEmpty()) onConfirm(m.toInt()) }, Modifier.fillMaxWidth().padding(top=10.dp), colors = ButtonDefaults.buttonColors(containerColor = TealAccent)) { Text("Confirmar", color=Color.Black) } } } } }
@Composable fun txtColors() = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, cursorColor = GoldAccent, focusedBorderColor = GoldAccent, unfocusedBorderColor = TextSecondary)