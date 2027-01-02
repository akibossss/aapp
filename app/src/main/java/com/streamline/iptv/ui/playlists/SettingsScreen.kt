package com.streamline.iptv.ui.playlists

import com.streamline.iptv.ui.t
import com.streamline.iptv.ui.serbian
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.streamline.iptv.ui.components.focusHighlight
import com.streamline.iptv.ui.components.dpadExit
import com.streamline.iptv.data.Playlist
import com.streamline.iptv.data.SourceType
import java.util.UUID
import com.streamline.iptv.data.PORTAL_URL
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(vm: PlaylistViewModel, onLoaded: () -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    fun add(type: SourceType, source: String) {
        vm.add(Playlist(UUID.randomUUID().toString(), name.ifBlank { "Playlist ${vm.playlists.size + 1}" },
            type, source, user.trim(), password))
        onLoaded()
    }

    fun webAddress() = address.trim().let { if ("://" in it) it else "http://$it" }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            add(SourceType.FILE, uri.toString())
        }
    }

    @Composable
    fun Field(value: String, label: String, secret: Boolean = false, change: (String) -> Unit) =
        OutlinedTextField(value, change, Modifier.fillMaxWidth().dpadExit(), label = { Text(label) }, singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(vm.dataSaver, vm::updateDataSaver, Modifier.focusHighlight(RoundedCornerShape(50)))
            Text(t("Data saver (up to 480p, if the stream offers it)", "Štednja podataka (do 480p, ako stream to nudi)"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!serbian.value, { vm.updateLanguage(false) }, { Text("English") }, Modifier.focusHighlight(RoundedCornerShape(50)))
            FilterChip(serbian.value, { vm.updateLanguage(true) }, { Text("Srpski") }, Modifier.focusHighlight(RoundedCornerShape(50)))
        }
        Text("Web portal", style = MaterialTheme.typography.titleLarge)
        Text(t("Turning this on sends the device model, app version, the name of the channel being watched and playlists added on the portal to the server.",
            "Uključivanjem se serveru šalju model uređaja, verzija aplikacije, naziv kanala koji se gleda i liste dodane preko portala."))
        Button({ vm.syncPortal(pair = true) }, Modifier.focusHighlight(RoundedCornerShape(50))) {
            Text(t("Connect / sync", "Poveži / sinhronizuj"))
        }
        if (vm.portalCode.isNotEmpty()) {
            Text("$PORTAL_URL/portal")
            Text(t("Code: ", "Kod: ") + vm.portalCode, style = MaterialTheme.typography.headlineMedium)
            // Picks up playlists while the user is typing them on the portal.
            LaunchedEffect(vm.portalCode) { repeat(60) { delay(10_000); vm.syncPortal() } }
        }
        Text(vm.portalStatus)
        vm.playlists.forEach { p ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.select(p); onLoaded() }, Modifier.weight(1f).focusHighlight(RoundedCornerShape(50))) { Text(p.name) }
                TextButton({ vm.remove(p) }, Modifier.focusHighlight(RoundedCornerShape(50))) { Text(t("Delete", "Obriši")) }
            }
        }
        vm.selected?.let { p -> PlaylistDetails(p) { vm.select(p) } }
        Text(t("Buffer (raise it if the picture stutters)", "Bafer (povećajte ako slika secka)"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(t("Small", "Mali"), t("Normal", "Normalan"), t("Large", "Veliki")).forEachIndexed { level, label ->
                FilterChip(vm.buffer == level, { vm.updateBuffer(level) }, { Text(label) }, Modifier.focusHighlight(RoundedCornerShape(50)))
            }
        }
        Text(t("Add playlist", "Dodaj listu"), style = MaterialTheme.typography.titleLarge)
        Field(name, t("Name (optional)", "Naziv (nije obavezno)")) { name = it }
        Field(address, t("M3U link or Xtream server", "M3U link ili Xtream server")) { address = it }
        Field(user, t("Xtream username", "Xtream korisničko ime")) { user = it }
        Field(password, t("Xtream password", "Xtream lozinka"), secret = true) { password = it }
        Button(modifier = Modifier.focusHighlight(RoundedCornerShape(50)), onClick = {
            if (address.isBlank()) message = t("Enter a link or server address.", "Unesite link ili adresu servera.")
            else add(if (user.isBlank()) SourceType.URL else SourceType.XTREAM, webAddress())
        }) { Text(t("Add from link or Xtream", "Dodaj preko linka ili Xtream-a")) }
        OutlinedButton(modifier = Modifier.focusHighlight(RoundedCornerShape(50)), onClick = {
            runCatching { picker.launch(arrayOf("*/*")) }
                .onFailure { message = t("This device has no file picker.", "Uređaj nema birač fajlova.") }
        }) { Text(t("Import M3U file", "Uvezi M3U fajl")) }
        Text(message, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun PlaylistDetails(p: Playlist, refresh: () -> Unit) {
    var reveal by remember(p.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium)
            when (p.type) {
                SourceType.FILE -> Text(t("File: ", "Fajl: ") + p.source)
                SourceType.URL -> Text("Link: " + if (reveal) p.source else "••••••••")
                SourceType.XTREAM -> {
                    Text("Server: ${p.source}")
                    Text(t("Username: ", "Korisnik: ") + p.user)
                    Text(t("Password: ", "Lozinka: ") + if (reveal) p.password else "••••••••")
                }
            }
            Row {
                if (p.type != SourceType.FILE) TextButton({ reveal = !reveal }, Modifier.focusHighlight(RoundedCornerShape(50))) {
                    Text(if (reveal) t("Hide", "Sakrij") else t("Show", "Prikaži"))
                }
                TextButton(refresh, Modifier.focusHighlight(RoundedCornerShape(50))) { Text(t("Refresh list", "Osveži listu")) }
            }
        }
    }
}
