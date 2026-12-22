package com.caelivern.caepinax.feature.settings

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxRadioCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSectionLabel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSubScreenHeader
import com.caelivern.caepinax.core.designsystem.components.CaepinaxTextField
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.BuiltInFont
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxFont
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.typography.sanitizeFontDisplayName
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TypographySettingsScreen(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    onImportedFontActivated: (String, FontFamily?) -> Unit,
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val fontState = LocalCaepinaxFont.current
    val vault = fontState.vault
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var previewFontId by rememberSaveable { mutableStateOf<String?>(null) }
    var statusMessage by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && vault != null) {
            scope.launch {
                busy = true
                try {
                    val rawTitle = withContext(Dispatchers.IO) {
                        context.contentResolver.query(
                            uri,
                            arrayOf(OpenableColumns.DISPLAY_NAME),
                            null,
                            null,
                            null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: "Imported font"
                    }
                    val cleanTitle = sanitizeFontDisplayName(rawTitle)
                    val (id, _) = vault.importFont(snapshot.importedFontNames.keys) {
                        requireNotNull(context.contentResolver.openInputStream(uri))
                    }
                    if (id !in snapshot.importedFontNames) {
                        preferencesStore.upsertImportedFontName(id, cleanTitle)
                    }
                    previewFontId = id
                    statusMessage = "Imported \"$cleanTitle\" — ready to preview."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    statusMessage = e.message ?: "Unable to import font. Choose a valid TTF or OTF up to 12 MiB."
                } finally {
                    busy = false
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("typography_settings_page"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CaepinaxSubScreenHeader(
                title = "Typography",
                subtitle = "Readable outdoor lettering and local FontVault",
                onBack = onBack
            )
        }

        item {
            CaepinaxPanel(active = true) {
                Text(
                    text = "Live Preview",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.accentText
                )
                Text(
                    text = "Sierra Crest Trail · 1,842 m",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fontState.fontFamily,
                    color = tokens.primaryInk,
                    modifier = Modifier.testTag("typography_live_preview")
                )
                Text(
                    text = "37.86510° N, 119.53833° W · 042° NE",
                    style = tabularTelemetryStyle(fontSizeSp = 13f),
                    color = tokens.secondaryInk
                )
                Text(
                    text = "Safety guarantee: Settings, navigation labels, and critical telemetry always stay in a readable system font when an imported custom font is active.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = tokens.secondaryInk,
                    modifier = Modifier.testTag("typography_safety_guarantee")
                )
            }
        }

        item { CaepinaxSectionLabel("Built-In Typefaces") }

        items(BuiltInFont.entries, key = { it.storedName }) { font ->
            CaepinaxRadioCard(
                title = font.displayName,
                description = font.description,
                selected = snapshot.fontId == font.storedName,
                onClick = {
                    scope.launch {
                        preferencesStore.setFontId(font.storedName)
                        onImportedFontActivated(font.storedName, null)
                    }
                },
                modifier = Modifier.testTag("font_option_${font.storedName.lowercase()}")
            )
        }

        item { CaepinaxSectionLabel("Local FontVault (${snapshot.importedFontNames.size}/20)") }

        item {
            CaepinaxPanel {
                CaepinaxOptionButton(
                    text = if (busy) "Validating Font…" else "Import Custom Font (TTF / OTF)",
                    enabled = !busy && vault != null,
                    onClick = {
                        runCatching { picker.launch(arrayOf("*/*")) }
                            .onFailure { statusMessage = "Document picker unavailable." }
                    }
                )
                Text(
                    text = "Stored locally in no-backup storage · Max 12 MiB per file · Validated SFNT header.",
                    fontSize = 12.sp,
                    color = tokens.secondaryInk
                )
                if (statusMessage.isNotBlank()) {
                    Text(text = statusMessage, fontSize = 13.sp, color = tokens.accentText)
                }

                val selectedPreview = previewFontId
                if (selectedPreview != null && selectedPreview in snapshot.importedFontNames && vault != null) {
                    var renameDraft by remember(selectedPreview) {
                        mutableStateOf(snapshot.importedFontNames.getValue(selectedPreview))
                    }
                    var loadedFamily by remember(selectedPreview) { mutableStateOf<FontFamily?>(null) }
                    var resolved by remember(selectedPreview) { mutableStateOf(false) }

                    LaunchedEffect(selectedPreview) {
                        loadedFamily = vault.resolve(selectedPreview, verifyIntegrity = true)
                        resolved = true
                    }

                    if (loadedFamily != null) {
                        Text(
                            text = "Aa Bb Cc 0123456789 · North Ridge",
                            fontFamily = loadedFamily,
                            fontSize = 20.sp,
                            color = tokens.primaryInk
                        )
                    } else if (resolved) {
                        Text(
                            text = "Font file unavailable or failed integrity check.",
                            fontSize = 13.sp,
                            color = tokens.telemetryError
                        )
                    }

                    CaepinaxTextField(
                        label = "Display Name",
                        value = renameDraft,
                        onValueChange = { renameDraft = it }
                    )

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        CaepinaxOptionButton(
                            text = if (snapshot.fontId == selectedPreview) "Active" else "Apply Font",
                            enabled = loadedFamily != null,
                            selected = snapshot.fontId == selectedPreview,
                            onClick = {
                                scope.launch {
                                    preferencesStore.setFontId(selectedPreview)
                                    onImportedFontActivated(selectedPreview, loadedFamily)
                                }
                            }
                        )
                        CaepinaxOptionButton(
                            text = "Rename",
                            enabled = renameDraft.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    preferencesStore.upsertImportedFontName(
                                        selectedPreview,
                                        sanitizeFontDisplayName(renameDraft)
                                    )
                                    statusMessage = "Renamed imported font."
                                }
                            }
                        )
                        CaepinaxOptionButton(
                            text = "Remove",
                            enabled = !busy,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        vault.removeFile(selectedPreview)
                                        preferencesStore.removeImportedFontName(selectedPreview)
                                        if (snapshot.fontId == selectedPreview) {
                                            onImportedFontActivated(BuiltInFont.SYSTEM.storedName, null)
                                        }
                                        previewFontId = null
                                        statusMessage = "Font removed."
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        )
                    }
                }

                snapshot.importedFontNames.forEach { (id, name) ->
                    CaepinaxOptionButton(
                        text = if (snapshot.fontId == id) "$name · Active" else name,
                        selected = snapshot.fontId == id,
                        onClick = {
                            previewFontId = id
                            statusMessage = ""
                        }
                    )
                }
            }
        }
    }
}
