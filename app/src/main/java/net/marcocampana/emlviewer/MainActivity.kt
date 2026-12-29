package net.marcocampana.emlviewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.marcocampana.emlviewer.eml.EmailAddress
import net.marcocampana.emlviewer.eml.EmlAttachment
import net.marcocampana.emlviewer.eml.EmlParser
import net.marcocampana.emlviewer.eml.ParsedEmail
import net.marcocampana.emlviewer.eml.formatSize
import net.marcocampana.emlviewer.io.AttachmentStorage
import net.marcocampana.emlviewer.updates.AppPrefs
import net.marcocampana.emlviewer.updates.UpdateChecker
import net.marcocampana.emlviewer.updates.UpdateResult
import net.marcocampana.emlviewer.updates.UpdateStatus

private val BrandBlue = Color(0xFF2563EB)
private val BrandBlueLight = Color(0xFF3B82F6)

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEFF6FF),
    onPrimaryContainer = Color(0xFF1E40AF),
    background = Color(0xFFF3F5F8),
    surface = Color.White,
    surfaceVariant = Color(0xFFF8FAFC),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1)
)

private val DarkColors = darkColorScheme(
    primary = BrandBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A5F),
    onPrimaryContainer = Color(0xFFBFDBFE),
    background = Color(0xFF0F131A),
    surface = Color(0xFF171C26),
    surfaceVariant = Color(0xFF1E2532),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155)
)

enum class BodyViewMode(val label: String) {
    HTML("HTML"),
    TEXT("Testo"),
    RAW("Sorgente")
}

class MainActivity : ComponentActivity() {
    private var incomingUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingUri = extractUriFromIntent(intent)

        setContent {
            val systemDark = isSystemInDarkTheme()
            var darkTheme by remember {
                mutableStateOf(AppPrefs.getDarkThemeOverride(this) ?: systemDark)
            }

            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors) {
                EmlViewerApp(
                    initialUri = incomingUri,
                    onUriConsumed = { incomingUri = null },
                    isDarkTheme = darkTheme,
                    onToggleTheme = {
                        darkTheme = !darkTheme
                        AppPrefs.setDarkThemeOverride(this, darkTheme)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractUriFromIntent(intent)?.let { incomingUri = it }
    }

    private fun extractUriFromIntent(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> intent.data
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmlViewerApp(
    initialUri: Uri?,
    onUriConsumed: () -> Unit,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val emailStack = remember { mutableStateListOf<ParsedEmail>() }
    val currentEmail = emailStack.lastOrNull()

    var isLoading by remember { mutableStateOf(false) }
    var viewMode by remember { mutableStateOf(BodyViewMode.HTML) }
    var allowRemoteImages by remember { mutableStateOf(false) }
    var showHeadersDialog by remember { mutableStateOf(false) }
    var showAttachmentsSheet by remember { mutableStateOf(false) }
    var showInlineAttachments by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    var autoUpdateEnabled by remember { mutableStateOf(AppPrefs.isAutoUpdateEnabled(context)) }
    var isCheckingUpdates by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateResult?>(null) }
    var updateBannerDismissed by remember { mutableStateOf(false) }

    var pendingSaveAttachment by remember { mutableStateOf<EmlAttachment?>(null) }

    fun loadEmailFromUri(uri: Uri) {
        scope.launch {
            isLoading = true
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val (name, bytes) = AttachmentStorage.readBytesAndName(context, uri)
                    EmlParser.parse(bytes, name)
                }
                emailStack.clear()
                emailStack.add(parsed)
                allowRemoteImages = false
                showInlineAttachments = false
                viewMode = when {
                    parsed.htmlBody != null -> BodyViewMode.HTML
                    parsed.textBody != null -> BodyViewMode.TEXT
                    else -> BodyViewMode.RAW
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Errore apertura file EML: ${e.message ?: "formato non valido"}")
            } finally {
                isLoading = false
            }
        }
    }

    fun openNestedEml(attachment: EmlAttachment) {
        scope.launch {
            isLoading = true
            try {
                val nested = withContext(Dispatchers.IO) {
                    EmlParser.parse(attachment.bytes, attachment.filename)
                }
                emailStack.add(nested)
                allowRemoteImages = false
                showInlineAttachments = false
                showAttachmentsSheet = false
                viewMode = when {
                    nested.htmlBody != null -> BodyViewMode.HTML
                    nested.textBody != null -> BodyViewMode.TEXT
                    else -> BodyViewMode.RAW
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Impossibile aprire l'EML annidato: ${e.message}")
            } finally {
                isLoading = false
            }
        }
    }

    fun runUpdateCheck(manual: Boolean) {
        scope.launch {
            isCheckingUpdates = true
            val result = withContext(Dispatchers.IO) {
                UpdateChecker.check(BuildConfig.VERSION_NAME, manual)
            }
            updateResult = result
            if (result.status == UpdateStatus.UPDATE_AVAILABLE) {
                updateBannerDismissed = false
            }
            isCheckingUpdates = false
            if (manual) {
                snackbarHostState.showSnackbar(result.message)
            }
        }
    }

    // Handle external intent URI
    LaunchedEffect(initialUri) {
        if (initialUri != null) {
            loadEmailFromUri(initialUri)
            onUriConsumed()
        }
    }

    // Auto-check updates on startup if enabled
    LaunchedEffect(Unit) {
        if (autoUpdateEnabled) {
            runUpdateCheck(manual = false)
        }
    }

    // Back button pops nested EML
    BackHandler(enabled = emailStack.size > 1) {
        emailStack.removeAt(emailStack.lastIndex)
        val prev = emailStack.lastOrNull()
        allowRemoteImages = false
        viewMode = when {
            prev?.htmlBody != null -> BodyViewMode.HTML
            prev?.textBody != null -> BodyViewMode.TEXT
            else -> BodyViewMode.RAW
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            loadEmailFromUri(uri)
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val att = pendingSaveAttachment
        pendingSaveAttachment = null
        if (destUri != null && att != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        AttachmentStorage.writeAttachmentToUri(context, destUri, att)
                    }
                    snackbarHostState.showSnackbar("Allegato salvato: ${att.filename}")
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar("Errore salvataggio: ${e.message}")
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Email,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "MC - EML Viewer",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { openDocumentLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Apri EML")
                    }
                    if (currentEmail != null && currentEmail.attachments.isNotEmpty()) {
                        IconButton(onClick = { showAttachmentsSheet = true }) {
                            BadgedBox(
                                badge = {
                                    Badge { Text("${currentEmail.regularAttachments.size}") }
                                }
                            ) {
                                Icon(Icons.Default.AttachFile, contentDescription = "Allegati")
                            }
                        }
                    }
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Tema"
                        )
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Impostazioni")
                    }
                    IconButton(onClick = { showInfoDialog = true }) {
                        Icon(Icons.Default.Info, contentDescription = "Info")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Update banner
            val upd = updateResult
            if (upd != null && upd.status == UpdateStatus.UPDATE_AVAILABLE && !updateBannerDismissed) {
                Surface(
                    color = Color(0xFFECFDF5),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Nuova versione v${upd.latestVersion ?: ""}",
                            color = Color(0xFF065F46),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { openExternalUrl(context, upd.releaseUrl) }) {
                            Text("Scarica", fontWeight = FontWeight.Bold)
                        }
                        IconButton(
                            onClick = { updateBannerDismissed = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Chiudi",
                                tint = Color(0xFF065F46),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Nested EML breadcrumb bar
            if (emailStack.size > 1 && currentEmail != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                emailStack.removeAt(emailStack.lastIndex)
                                val prev = emailStack.lastOrNull()
                                allowRemoteImages = false
                                viewMode = when {
                                    prev?.htmlBody != null -> BodyViewMode.HTML
                                    prev?.textBody != null -> BodyViewMode.TEXT
                                    else -> BodyViewMode.RAW
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Torna indietro",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "EML annidato: ${currentEmail.sourceLabel}",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            when {
                isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                currentEmail == null -> {
                    EmptyStateScreen(
                        onPickFile = { openDocumentLauncher.launch(arrayOf("*/*")) }
                    )
                }

                else -> {
                    EmailDetailScreen(
                        email = currentEmail,
                        viewMode = viewMode,
                        onViewModeChange = { viewMode = it },
                        allowRemoteImages = allowRemoteImages,
                        onAllowRemoteImages = { allowRemoteImages = true },
                        onShowHeaders = { showHeadersDialog = true },
                        onOpenAttachments = { showAttachmentsSheet = true },
                        onCopyText = {
                            currentEmail.textBody?.let { txt ->
                                copyToClipboard(context, "Testo email", txt)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Testo copiato negli appunti.")
                                }
                            }
                        },
                        onCopyAddress = { addr ->
                            copyToClipboard(context, "Indirizzo", addr)
                            scope.launch {
                                snackbarHostState.showSnackbar("Copiato: $addr")
                            }
                        },
                        onOpenExternalUrl = { url -> openExternalUrl(context, url) }
                    )
                }
            }
        }
    }

    // Attachments Bottom Sheet
    if (showAttachmentsSheet && currentEmail != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAttachmentsSheet = false },
            sheetState = sheetState
        ) {
            AttachmentsSheetContent(
                email = currentEmail,
                showInline = showInlineAttachments,
                onToggleShowInline = { showInlineAttachments = it },
                onSaveAllToDownloads = { list ->
                    scope.launch {
                        try {
                            val count = withContext(Dispatchers.IO) {
                                AttachmentStorage.saveAllToDownloads(context, list)
                            }
                            showAttachmentsSheet = false
                            snackbarHostState.showSnackbar("Salvati $count allegati in Download/MC-EML-Viewer")
                        } catch (e: Exception) {
                            snackbarHostState.showSnackbar("Errore salvataggio: ${e.message}")
                        }
                    }
                },
                onSaveAs = { att ->
                    pendingSaveAttachment = att
                    createDocumentLauncher.launch(att.filename)
                },
                onOpen = { att ->
                    if (att.isEml) {
                        openNestedEml(att)
                    } else {
                        try {
                            AttachmentStorage.openAttachmentWithSystem(context, att)
                        } catch (e: Exception) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Nessuna app trovata per aprire ${att.filename}")
                            }
                        }
                    }
                },
                onShare = { att ->
                    try {
                        AttachmentStorage.shareAttachment(context, att)
                    } catch (e: Exception) {
                        scope.launch {
                            snackbarHostState.showSnackbar("Errore condivisione: ${e.message}")
                        }
                    }
                }
            )
        }
    }

    // Full Headers Dialog
    if (showHeadersDialog && currentEmail != null) {
        AlertDialog(
            onDismissRequest = { showHeadersDialog = false },
            title = { Text("Intestazioni complete", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(currentEmail.headers) { h ->
                        Column {
                            Text(
                                h.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            SelectionContainer {
                                Text(h.value, fontSize = 12.sp)
                            }
                            HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHeadersDialog = false }) { Text("Chiudi") }
            }
        )
    }

    // Settings Dialog
    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Impostazioni", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Controlla aggiornamenti all'avvio",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                "Verifica in background su GitHub se esiste una nuova versione.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = autoUpdateEnabled,
                            onCheckedChange = { enabled ->
                                autoUpdateEnabled = enabled
                                AppPrefs.setAutoUpdateEnabled(context, enabled)
                            }
                        )
                    }

                    HorizontalDivider()

                    val statusText = when {
                        isCheckingUpdates -> "Controllo aggiornamenti su GitHub..."
                        updateResult != null -> updateResult!!.message
                        else -> "Versione installata: v${BuildConfig.VERSION_NAME}"
                    }
                    Text(
                        text = statusText,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { runUpdateCheck(manual = true) },
                            enabled = !isCheckingUpdates
                        ) {
                            Text("Controlla ora")
                        }
                        if (updateResult?.status == UpdateStatus.UPDATE_AVAILABLE) {
                            Button(onClick = {
                                openExternalUrl(
                                    context,
                                    updateResult?.releaseUrl ?: UpdateChecker.RELEASES_URL
                                )
                            }) {
                                Text("Scarica")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettingsDialog = false }) { Text("Chiudi") }
            }
        )
    }

    // Info Dialog
    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Email,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("MC - EML Viewer", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            "Versione v${BuildConfig.VERSION_NAME}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Visualizzatore leggero e veloce di file .eml per Android con supporto a HTML, testo, allegati e PEC/EML annidati.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            InfoRow("Autore", "Marco Campana")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Sito web", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "marcocampana.net",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        openExternalUrl(context, "https://marcocampana.net")
                                    }
                                )
                            }
                            InfoRow("Versione", "v${BuildConfig.VERSION_NAME}")
                            InfoRow("Licenza", "MIT")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { openExternalUrl(context, "https://marcocampana.net") }) {
                    Text("Visita sito")
                }
            },
            confirmButton = {
                Button(onClick = { showInfoDialog = false }) { Text("Chiudi") }
            }
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyStateScreen(onPickFile: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Email,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("Apri un file EML", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Scegli un file .eml dal tuo dispositivo oppure tocca direttamente un file .eml da File Manager, WhatsApp, Telegram o Gmail.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onPickFile,
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scegli file EML...", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun EmailDetailScreen(
    email: ParsedEmail,
    viewMode: BodyViewMode,
    onViewModeChange: (BodyViewMode) -> Unit,
    allowRemoteImages: Boolean,
    onAllowRemoteImages: () -> Unit,
    onShowHeaders: () -> Unit,
    onOpenAttachments: () -> Unit,
    onCopyText: () -> Unit,
    onCopyAddress: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Header section
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            text = email.subject,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 22.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "${email.fileSizeDisplay} • ${email.parseTimeMs} ms",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (email.from.isNotEmpty()) {
                    AddressRow("Da", email.from, onCopyAddress)
                }
                if (email.to.isNotEmpty()) {
                    AddressRow("A", email.to, onCopyAddress)
                }
                if (email.cc.isNotEmpty()) {
                    AddressRow("Cc", email.cc, onCopyAddress)
                }
                if (email.date != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "DATA",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(42.dp)
                        )
                        Text(email.date, fontSize = 12.5.sp)
                    }
                }

                // Controls row: View mode + quick actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SingleChoiceSegmentedButtonRow {
                        val modes = BodyViewMode.entries
                        modes.forEachIndexed { idx, mode ->
                            val enabled = when (mode) {
                                BodyViewMode.HTML -> email.htmlBody != null
                                BodyViewMode.TEXT -> email.textBody != null
                                BodyViewMode.RAW -> true
                            }
                            SegmentedButton(
                                selected = viewMode == mode,
                                onClick = { if (enabled) onViewModeChange(mode) },
                                enabled = enabled,
                                shape = SegmentedButtonDefaults.itemShape(idx, modes.size)
                            ) {
                                Text(mode.label, fontSize = 12.sp)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = onShowHeaders,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Header", fontSize = 12.sp)
                        }
                        if (email.textBody != null) {
                            IconButton(
                                onClick = onCopyText,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copia testo",
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }

                // Prominent attachments bar when attachments are present
                if (email.attachments.isNotEmpty()) {
                    val regCount = email.regularAttachments.size
                    val totalSize = formatSize(email.regularAttachments.sumOf { it.size })
                    FilledTonalButton(
                        onClick = onOpenAttachments,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.AttachFile,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        val label = if (regCount > 0) {
                            "Allegati ($regCount) • $totalSize — Tocca per salvare o aprire"
                        } else {
                            "Immagini inline (${email.inlineAttachments.size}) — Tocca per visualizzare"
                        }
                        Text(label, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        HorizontalDivider()

        // Remote images warning banner
        if (viewMode == BodyViewMode.HTML && email.hasRemoteImages && !allowRemoteImages) {
            Surface(
                color = Color(0xFFFFFBEB),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Immagini remote bloccate per privacy.",
                        color = Color(0xFF92400E),
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onAllowRemoteImages) {
                        Text("Carica", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Body content
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(if (viewMode == BodyViewMode.HTML) Color.White else MaterialTheme.colorScheme.surface)
        ) {
            when (viewMode) {
                BodyViewMode.HTML -> {
                    val html = email.htmlBody
                    if (html != null) {
                        HtmlEmailWebView(
                            html = html,
                            allowRemoteImages = allowRemoteImages,
                            onExternalLink = onOpenExternalUrl
                        )
                    } else {
                        EmptyBodyNotice("Nessun contenuto HTML disponibile.")
                    }
                }

                BodyViewMode.TEXT -> {
                    val txt = email.textBody
                    if (txt != null) {
                        SelectionContainer {
                            Text(
                                text = txt,
                                fontSize = 14.5.sp,
                                lineHeight = 22.sp,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp)
                            )
                        }
                    } else {
                        EmptyBodyNotice("Nessun testo semplice disponibile.")
                    }
                }

                BodyViewMode.RAW -> {
                    val preview = buildString {
                        append(email.rawPreview)
                        if (email.rawTruncated) {
                            append("\n\n--- [Sorgente troncato a 192 KB per mantenere la velocità] ---")
                        }
                    }
                    SelectionContainer {
                        Text(
                            text = preview,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddressRow(
    label: String,
    addresses: List<EmailAddress>,
    onCopyAddress: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .width(42.dp)
                .padding(top = 4.dp)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f)
        ) {
            addresses.forEach { a ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.clickable { onCopyAddress(a.address) }
                ) {
                    val text = if (!a.name.isNullOrBlank()) "${a.name} <${a.address}>" else a.address
                    Text(
                        text = text,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyBodyNotice(message: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HtmlEmailWebView(
    html: String,
    allowRemoteImages: Boolean,
    onExternalLink: (String) -> Unit
) {
    val wrappedHtml = remember(html, allowRemoteImages) {
        buildWrappedHtml(html, allowRemoteImages)
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.blockNetworkLoads = !allowRemoteImages
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString() ?: return false
                        val lower = url.lowercase()
                        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
                            onExternalLink(url)
                            return true
                        }
                        return true
                    }
                }
            }
        },
        update = { webView ->
            webView.settings.blockNetworkLoads = !allowRemoteImages
            val tagKey = "$allowRemoteImages:${wrappedHtml.hashCode()}"
            if (webView.tag != tagKey) {
                webView.tag = tagKey
                webView.loadDataWithBaseURL(null, wrappedHtml, "text/html", "UTF-8", null)
            }
        }
    )
}

private fun buildWrappedHtml(html: String, allowRemote: Boolean): String {
    val csp = if (allowRemote) {
        "default-src 'none'; script-src 'none'; img-src data: blob: https: http:; style-src 'unsafe-inline' https: http:; font-src data: https: http:;"
    } else {
        "default-src 'none'; script-src 'none'; img-src data: blob:; style-src 'unsafe-inline'; font-src data:;"
    }
    val headInject = """
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <meta http-equiv="Content-Security-Policy" content="$csp">
        <style>
          html, body {
            margin: 0;
            padding: 14px 16px;
            background: #ffffff;
            color: #111827;
            font-family: sans-serif;
            font-size: 15px;
            line-height: 1.55;
            word-wrap: break-word;
            overflow-wrap: break-word;
          }
          img { max-width: 100%; height: auto; }
          table { max-width: 100%; }
          a { color: #2563eb; }
        </style>
    """.trimIndent()

    return when {
        Regex("(?i)<head[\\s>]").containsMatchIn(html) ->
            html.replaceFirst(Regex("(?i)<head([^>]*)>"), "<head$1>$headInject")
        Regex("(?i)<html[\\s>]").containsMatchIn(html) ->
            html.replaceFirst(Regex("(?i)<html([^>]*)>"), "<html$1><head>$headInject</head>")
        else ->
            "<!DOCTYPE html><html><head>$headInject</head><body>$html</body></html>"
    }
}

@Composable
private fun AttachmentsSheetContent(
    email: ParsedEmail,
    showInline: Boolean,
    onToggleShowInline: (Boolean) -> Unit,
    onSaveAllToDownloads: (List<EmlAttachment>) -> Unit,
    onSaveAs: (EmlAttachment) -> Unit,
    onOpen: (EmlAttachment) -> Unit,
    onShare: (EmlAttachment) -> Unit
) {
    val visible = if (showInline) email.attachments else email.regularAttachments
    val inlineCount = email.inlineAttachments.size
    val totalSize = formatSize(visible.sumOf { it.size })

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Allegati (${visible.size})",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            if (visible.isNotEmpty()) {
                Text(totalSize, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (visible.isNotEmpty()) {
            Button(
                onClick = { onSaveAllToDownloads(visible) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Salva tutti in Download", fontWeight = FontWeight.SemiBold)
            }
        }

        if (inlineCount > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleShowInline(!showInline) }
            ) {
                Checkbox(checked = showInline, onCheckedChange = onToggleShowInline)
                Text("Mostra anche immagini inline ($inlineCount)", fontSize = 13.sp)
            }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(visible, key = { it.index }) { att ->
                AttachmentItemCard(
                    att = att,
                    onSaveAs = { onSaveAs(att) },
                    onOpen = { onOpen(att) },
                    onShare = { onShare(att) }
                )
            }
        }
    }
}

@Composable
private fun AttachmentItemCard(
    att: EmlAttachment,
    onSaveAs: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit
) {
    val (badgeBg, badgeFg, badgeText) = badgeStyle(att.extension, att.mimeType)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(badgeText, color = badgeFg, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        att.filename,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${att.sizeDisplay} • ${att.mimeType}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSaveAs,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Salva", fontSize = 12.5.sp)
                }
                Button(
                    onClick = onOpen,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(
                        if (att.isEml) Icons.Default.Email else Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (att.isEml) "Visualizza" else "Apri", fontSize = 12.5.sp)
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = "Condividi", modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

private fun badgeStyle(ext: String, mime: String): Triple<Color, Color, String> = when {
    ext == "pdf" || mime == "application/pdf" -> Triple(Color(0xFFFEE2E2), Color(0xFFB91C1C), "PDF")
    ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp") || mime.startsWith("image/") ->
        Triple(Color(0xFFE0F2FE), Color(0xFF0369A1), (ext.ifEmpty { "IMG" }).take(4).uppercase())
    ext in setOf("doc", "docx", "odt", "rtf") -> Triple(Color(0xFFDBEAFE), Color(0xFF1D4ED8), ext.uppercase())
    ext in setOf("xls", "xlsx", "csv", "ods") -> Triple(Color(0xFFDCFCE7), Color(0xFF15803D), ext.uppercase())
    ext in setOf("zip", "rar", "7z", "tar", "gz") -> Triple(Color(0xFFFEF3C7), Color(0xFFB45309), ext.uppercase())
    ext == "eml" || mime == "message/rfc822" -> Triple(Color(0xFFEDE9FE), Color(0xFF6D28D9), "EML")
    ext in setOf("p7m", "p7s") -> Triple(Color(0xFFFCE7F3), Color(0xFFBE185D), ext.uppercase())
    else -> Triple(Color(0xFFE2E8F0), Color(0xFF334155), (ext.ifEmpty { "FILE" }).take(4).uppercase())
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun openExternalUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}
