package com.lorebox.app.ui.addons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lorebox.app.data.SourceKind
import com.lorebox.app.data.source.InstalledAddon
import com.lorebox.app.data.source.komikku.ContentWarning
import com.lorebox.app.data.source.komikku.KomikkuExtension
import com.lorebox.app.data.source.komikku.KomikkuStore
import com.lorebox.app.data.source.lnreader.LnReaderPlugin
import com.lorebox.app.data.source.lnreader.LnReaderStore
import com.lorebox.app.ui.components.ConfirmDialog
import com.lorebox.app.ui.components.iconForKind
import com.lorebox.app.ui.components.toneForKind
import com.lorebox.app.ui.explore.ScreenTopBar
import com.lorebox.app.ui.theme.Ember
import com.lorebox.app.ui.theme.Gold
import com.lorebox.app.ui.theme.Muted
import com.lorebox.app.ui.theme.Paper
import com.lorebox.app.ui.theme.Tide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class StoreKind { ALL, KOMIKKU, LNREADER }

private data class StoreStatus(val text: String, val isError: Boolean)

/** How many cards each catalog shows on the combined "All" view before you open its full list. */
private const val PREVIEW_COUNT = 10

/**
 * Add-ons tab: the Komikku extension catalog and the LNReader novel-plugin catalog sit directly
 * in this screen — search both at once, filter by kind or language, and tap Install on a card.
 * A Stremio addon (manifest URL) or Lorebox plugin (base URL) can also be added by pasting its
 * address. Installed add-ons show up as sources on Home.
 */
@Composable
fun AddonsScreen(
    addons: List<InstalledAddon>,
    /** Fetches and stores a pasted addon address; throws SourceException with a readable message. */
    onInstall: suspend (String) -> InstalledAddon,
    /** Downloads, loads and records a Komikku extension from the catalog list. */
    onInstallExtension: suspend (KomikkuExtension) -> InstalledAddon,
    /** Downloads, starts and records an LNReader plugin from the catalog list. */
    onInstallPlugin: suspend (LnReaderPlugin) -> InstalledAddon,
    onRemove: (InstalledAddon) -> Unit,
    onBack: (() -> Unit)?,
    /** Installed add-ons that couldn't be turned into working sources, keyed by add-on key. */
    loadErrors: Map<String, String> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()

    // ---- pasted address --------------------------------------------------------------------
    var url by rememberSaveable { mutableStateOf("") }
    var installingUrl by remember { mutableStateOf(false) }
    var urlMessage by remember { mutableStateOf<String?>(null) }
    var urlMessageIsError by remember { mutableStateOf(false) }

    // ---- store catalogs --------------------------------------------------------------------
    var extCatalog by remember { mutableStateOf<List<KomikkuExtension>?>(null) }
    var extError by remember { mutableStateOf<String?>(null) }
    var extReload by remember { mutableStateOf(0) }

    var lnCatalog by remember { mutableStateOf<List<LnReaderPlugin>?>(null) }
    var lnError by remember { mutableStateOf<String?>(null) }
    var lnReload by remember { mutableStateOf(0) }

    LaunchedEffect(extReload) {
        extError = null
        try {
            extCatalog = KomikkuStore.fetchIndex()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            extError = e.message?.takeIf { it.isNotBlank() } ?: "Couldn't load the extension catalogs."
        }
    }
    LaunchedEffect(lnReload) {
        lnError = null
        try {
            lnCatalog = LnReaderStore.fetchIndex()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lnError = e.message?.takeIf { it.isNotBlank() } ?: "Couldn't load the LNReader plugin catalog."
        }
    }

    // ---- store filters ---------------------------------------------------------------------
    var kindName by rememberSaveable { mutableStateOf(StoreKind.ALL.name) }
    val kind = runCatching { StoreKind.valueOf(kindName) }.getOrDefault(StoreKind.ALL)
    var query by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    var showAdult by rememberSaveable { mutableStateOf(false) }

    // ---- store actions ---------------------------------------------------------------------
    var installingExt by remember { mutableStateOf<String?>(null) }
    var installingLn by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<StoreStatus?>(null) }
    var pendingRemoval by remember { mutableStateOf<InstalledAddon?>(null) }

    val extInstalled = remember(addons) {
        addons.filter { it.type == KomikkuStore.TYPE }.associateBy { it.id }
    }
    val lnInstalled = remember(addons) {
        addons.filter { it.type == LnReaderStore.TYPE }.associateBy { it.id }
    }

    // Language chips are shown as display labels; the two catalogs use different label sets for
    // some languages, so each catalog keeps matching against its own labels.
    val extLanguages = remember(extCatalog) {
        extCatalog?.let { all ->
            KomikkuStore.availableLanguages(all).map { KomikkuStore.languageLabel(it) }.distinct()
        } ?: emptyList()
    }
    val lnLanguages = remember(lnCatalog) {
        lnCatalog?.let { all ->
            LnReaderStore.availableLanguages(all).map { LnReaderStore.languageLabel(it) }.distinct()
        } ?: emptyList()
    }
    val languageOptions = remember(kind, extLanguages, lnLanguages) {
        when (kind) {
            StoreKind.KOMIKKU -> extLanguages
            StoreKind.LNREADER -> lnLanguages
            StoreKind.ALL -> (extLanguages + lnLanguages).distinct()
        }
    }

    fun selectKind(next: StoreKind) {
        kindName = next.name
        val available = when (next) {
            StoreKind.KOMIKKU -> extLanguages
            StoreKind.LNREADER -> lnLanguages
            StoreKind.ALL -> (extLanguages + lnLanguages).distinct()
        }
        if (language != null && language !in available) language = null
    }

    val showExtensions = kind != StoreKind.LNREADER
    val showPlugins = kind != StoreKind.KOMIKKU

    // ---- filtered, installed-first results -------------------------------------------------
    val extFiltered = remember(extCatalog, query, language, showAdult, extInstalled) {
        val all = extCatalog ?: return@remember emptyList()
        val base = KomikkuStore.filter(all, query, language = null, showAdult = showAdult, installed = extInstalled.keys)
        if (language == null) base
        else base.filter { ext -> ext.sources.any { KomikkuStore.languageLabel(it.language) == language } }
    }
    // Matches that exist in the extension catalog but are hidden only because of their content warning.
    val extHidden = remember(extCatalog, query, language, showAdult) {
        val all = extCatalog
        if (all == null || showAdult) 0
        else KomikkuStore.filter(all, query, language = null, showAdult = true, installed = emptySet())
            .count { ext ->
                ext.contentWarning != ContentWarning.SAFE &&
                    (language == null || ext.sources.any { KomikkuStore.languageLabel(it.language) == language })
            }
    }
    val lnFiltered = remember(lnCatalog, query, language, lnInstalled) {
        val all = lnCatalog ?: return@remember emptyList()
        val base = LnReaderStore.filter(all, query, language = null, installed = lnInstalled.keys)
        if (language == null) base
        else base.filter { LnReaderStore.languageLabel(it.lang) == language }
    }

    // While a search runs on the combined view, a catalog with no matches steps aside if the other
    // one has some; the "no match" card only shows when nothing at all was found.
    val extSectionVisible = showExtensions &&
        (extCatalog == null || extFiltered.isNotEmpty() || !(showPlugins && lnFiltered.isNotEmpty()))
    val lnSectionVisible = showPlugins &&
        (lnCatalog == null || lnFiltered.isNotEmpty() || !(showExtensions && extFiltered.isNotEmpty()))

    // On the combined "All" view with no search, each catalog shows its first few cards (installed
    // ones first) and a "Show all" pill opens that catalog's full list. A search shows every match.
    val preview = kind == StoreKind.ALL && query.isBlank()
    val extShown = if (preview) extFiltered.take(PREVIEW_COUNT) else extFiltered
    val lnShown = if (preview) lnFiltered.take(PREVIEW_COUNT) else lnFiltered

    fun submitUrl() {
        val candidate = url.trim()
        if (candidate.isEmpty() || installingUrl) return
        installingUrl = true
        urlMessage = null
        scope.launch {
            val result = runCatching { onInstall(candidate) }
            installingUrl = false
            result.fold(
                onSuccess = { installed ->
                    url = ""
                    urlMessageIsError = false
                    urlMessage = "Installed \"${installed.name}\". Find it under Home → ${installed.kind.ifBlank { "film" }.let { SourceKind.fromKey(it).plural }}."
                },
                onFailure = { error ->
                    urlMessageIsError = true
                    urlMessage = error.message?.takeIf { it.isNotBlank() } ?: "Couldn't install that add-on."
                },
            )
        }
    }

    fun installExtension(extension: KomikkuExtension) {
        if (installingExt != null) return
        installingExt = extension.packageName
        status = null
        scope.launch {
            val result = runCatching { onInstallExtension(extension) }
            installingExt = null
            result.fold(
                onSuccess = { addon ->
                    status = StoreStatus(
                        "\"${addon.name}\" is installed. Its titles are now on Home, and all its sources are under All sources and in Search.",
                        isError = false,
                    )
                },
                onFailure = { error ->
                    status = StoreStatus(
                        error.message?.takeIf { it.isNotBlank() } ?: "Couldn't install ${extension.name}.",
                        isError = true,
                    )
                },
            )
        }
    }

    fun installPlugin(plugin: LnReaderPlugin) {
        if (installingLn != null) return
        installingLn = plugin.id
        status = null
        scope.launch {
            val result = runCatching { onInstallPlugin(plugin) }
            installingLn = null
            result.fold(
                onSuccess = { addon ->
                    status = StoreStatus(
                        "\"${addon.name}\" is installed. Its novels are now on Home, and the source is under All sources and in Search.",
                        isError = false,
                    )
                },
                onFailure = { error ->
                    status = StoreStatus(
                        error.message?.takeIf { it.isNotBlank() } ?: "Couldn't install ${plugin.name}.",
                        isError = true,
                    )
                },
            )
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item(key = "top_bar") {
            ScreenTopBar(title = "Add-ons", subtitle = "Extensions, Stremio addons & plugins", onBack = onBack)
        }

        item(key = "search") {
            StoreSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search extensions & novel plugins, e.g. MangaDex, Royal Road…",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp),
            )
        }

        item(key = "kinds") {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp),
            ) {
                StoreKind.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = kind == option,
                        onClick = { selectKind(option) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = StoreKind.entries.size),
                        icon = { SegmentedButtonDefaults.Icon(active = kind == option) },
                        label = {
                            Text(
                                text = when (option) {
                                    StoreKind.ALL -> "All"
                                    StoreKind.KOMIKKU -> "Extensions"
                                    StoreKind.LNREADER -> "Plugins"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        if (languageOptions.isNotEmpty()) {
            item(key = "languages") {
                LanguageFilter(
                    language = language,
                    options = languageOptions,
                    onSelect = { language = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp),
                )
            }
        }

        if (showExtensions) {
            item(key = "adult_toggle") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    ListItem(
                        headlineContent = {
                            Text("Show adult & mixed content", style = MaterialTheme.typography.titleSmall)
                        },
                        supportingContent = { Text("Off: only extensions marked safe are listed.") },
                        trailingContent = {
                            Switch(checked = showAdult, onCheckedChange = { showAdult = it })
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        }

        status?.let { current ->
            item(key = "status") {
                StatusBanner(
                    text = current.text,
                    isError = current.isError,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 12.dp),
                )
            }
        }

        // ---- Komikku extensions ------------------------------------------------------------
        if (extSectionVisible) {
            val extAll = extCatalog
            item(key = "ext_header") {
                StoreSectionHeader(
                    title = "Komikku extensions",
                    countText = when {
                        extAll == null -> ""
                        extFiltered.size == extAll.size -> extAll.size.toString()
                        else -> "${extFiltered.size} of ${extAll.size}"
                    },
                    tone = Tide,
                    icon = Icons.Rounded.Extension,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 24.dp, bottom = 8.dp),
                )
            }
            when {
                extAll != null && extFiltered.isEmpty() -> item(key = "ext_empty") {
                    StoreEmptyCard(
                        title = "No extensions match",
                        message = if (extHidden > 0) {
                            "$extHidden matching extension${if (extHidden == 1) " is" else "s are"} hidden because ${if (extHidden == 1) "it's" else "they're"} marked mixed or adult. Turn on \"Show adult & mixed content\" above to include ${if (extHidden == 1) "it" else "them"}."
                        } else {
                            "Try a different search or another language."
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    )
                }
                extAll != null -> {
                    items(extShown, key = { "ext_${it.packageName}" }) { extension ->
                        val installedAddon = extInstalled[extension.packageName]
                        ExtensionCard(
                            extension = extension,
                            installedAddon = installedAddon,
                            installing = installingExt == extension.packageName,
                            actionsEnabled = installingExt == null,
                            onInstall = { installExtension(extension) },
                            onRemove = installedAddon?.let { addon -> { pendingRemoval = addon } },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 5.dp),
                        )
                    }
                    if (extShown.size < extFiltered.size) {
                        item(key = "ext_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 5.dp),
                            ) {
                                StoreMorePill(
                                    text = "Show all ${extFiltered.size} extensions",
                                    onClick = { selectKind(StoreKind.KOMIKKU) },
                                )
                            }
                        }
                    }
                }
                extError != null -> item(key = "ext_error") {
                    StoreErrorCard(
                        title = "The extension catalogs didn't load",
                        message = extError.orEmpty(),
                        onRetry = { extReload++ },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    )
                }
                else -> item(key = "ext_loading") {
                    StoreLoading(
                        label = "Loading the extension catalogs…",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp),
                    )
                }
            }
        }

        // ---- LNReader plugins --------------------------------------------------------------
        if (lnSectionVisible) {
            val lnAll = lnCatalog
            item(key = "ln_header") {
                StoreSectionHeader(
                    title = "LNReader plugins",
                    countText = when {
                        lnAll == null -> ""
                        lnFiltered.size == lnAll.size -> lnAll.size.toString()
                        else -> "${lnFiltered.size} of ${lnAll.size}"
                    },
                    tone = Gold,
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 24.dp, bottom = 8.dp),
                )
            }
            when {
                lnAll != null && lnFiltered.isEmpty() -> item(key = "ln_empty") {
                    StoreEmptyCard(
                        title = "No plugins match",
                        message = "Try a different search or another language.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    )
                }
                lnAll != null -> {
                    items(lnShown, key = { "plugin_${it.id}" }) { plugin ->
                        val installedAddon = lnInstalled[plugin.id]
                        LnPluginCard(
                            plugin = plugin,
                            installedAddon = installedAddon,
                            installing = installingLn == plugin.id,
                            actionsEnabled = installingLn == null,
                            onInstall = { installPlugin(plugin) },
                            onRemove = installedAddon?.let { addon -> { pendingRemoval = addon } },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 5.dp),
                        )
                    }
                    if (lnShown.size < lnFiltered.size) {
                        item(key = "ln_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 5.dp),
                            ) {
                                StoreMorePill(
                                    text = "Show all ${lnFiltered.size} plugins",
                                    onClick = { selectKind(StoreKind.LNREADER) },
                                )
                            }
                        }
                    }
                }
                lnError != null -> item(key = "ln_error") {
                    StoreErrorCard(
                        title = "The LNReader plugin catalog didn't load",
                        message = lnError.orEmpty(),
                        onRetry = { lnReload++ },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    )
                }
                else -> item(key = "ln_loading") {
                    StoreLoading(
                        label = "Loading the plugin catalog…",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp),
                    )
                }
            }
        }

        // ---- add by address ----------------------------------------------------------------
        item(key = "manual_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 26.dp),
            ) {
                StoreSectionHeader(
                    title = "Add by address",
                    countText = "",
                    tone = MaterialTheme.colorScheme.primary,
                    icon = Icons.Rounded.Link,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Paste the address of a Stremio addon (its manifest.json link) or a Lorebox plugin (its base address). Lorebox checks it right away, then adds it to Home.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted,
                    modifier = Modifier.padding(start = 48.dp, end = 4.dp),
                )
            }
        }

        item(key = "url_field") {
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp),
            ) {
                UrlField(
                    value = url,
                    onValueChange = {
                        url = it
                        if (urlMessage != null) urlMessage = null
                    },
                    installing = installingUrl,
                    onSubmit = ::submitUrl,
                )
            }
        }

        urlMessage?.let { text ->
            item(key = "url_message") {
                StatusBanner(
                    text = text,
                    isError = urlMessageIsError,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp),
                )
            }
        }

        // ---- installed ---------------------------------------------------------------------
        item(key = "installed_header") {
            StoreSectionHeader(
                title = "Installed",
                countText = addons.size.toString(),
                tone = MaterialTheme.colorScheme.primary,
                icon = Icons.Rounded.CheckCircle,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 26.dp, bottom = 8.dp),
            )
        }

        if (addons.isEmpty()) {
            item(key = "installed_empty") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "No add-ons yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = Paper,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "The built-in sources already cover manga and manhwa (MangaDex), classic novels (Project Gutenberg) and public-domain films (Internet Archive). Install an extension or novel plugin from the lists above to add more, or bring your own: Stremio addons for streams and catalogs, or Lorebox plugins for other comic, novel and film sources.",
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                            color = Muted,
                        )
                    }
                }
            }
        } else {
            items(addons, key = { "addon_${it.key}" }) { addon ->
                AddonCard(
                    addon = addon,
                    loadError = loadErrors[addon.key],
                    onRemove = { pendingRemoval = addon },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 5.dp),
                )
            }
        }

        item(key = "how") {
            HowCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 26.dp),
            )
        }
    }

    val removal = pendingRemoval
    if (removal != null) {
        ConfirmDialog(
            title = "Remove ${removal.name}?",
            message = "It is deleted from this device and its sources disappear from Home. Series you already follow from this source stay in your library, but you won't be able to open new chapters until you install it again.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = {
                onRemove(removal)
                pendingRemoval = null
                status = StoreStatus("Removed \"${removal.name}\".", isError = false)
            },
            onDismiss = { pendingRemoval = null },
        )
    }
}

@Composable
private fun StoreSectionHeader(
    title: String,
    countText: String,
    tone: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(tone.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = Paper,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (countText.isNotBlank()) {
            Text(
                text = countText,
                style = MaterialTheme.typography.labelLarge,
                color = Muted,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageFilter(
    language: String?,
    options: List<String>,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = language ?: "All languages",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("Language") },
            leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("All languages") },
                onClick = {
                    onSelect(null)
                    expanded = false
                },
                leadingIcon = if (language == null) {
                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                } else {
                    null
                },
            )
            options.forEach { label ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onSelect(label)
                        expanded = false
                    },
                    leadingIcon = if (language == label) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusBanner(text: String, isError: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun StoreLoading(label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(12.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}

@Composable
private fun StoreErrorCard(
    title: String,
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Paper,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Try again", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun StoreEmptyCard(title: String, message: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Paper,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
    }
}

@Composable
private fun UrlField(
    value: String,
    onValueChange: (String) -> Unit,
    installing: Boolean,
    onSubmit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            enabled = !installing,
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            placeholder = {
                Text(
                    text = "https://…/manifest.json",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
        )
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onSubmit,
            enabled = value.isNotBlank() && !installing,
        ) {
            if (installing) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            } else {
                Text("Install", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun AddonCard(
    addon: InstalledAddon,
    loadError: String?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isStremio = addon.type == "stremio"
    val isKomikku = addon.type == KomikkuStore.TYPE
    val isLnReader = addon.type == LnReaderStore.TYPE
    val kind = SourceKind.fromKey(addon.kind.ifBlank { "film" })
    val tone = when {
        isStremio -> Gold
        isKomikku -> Tide
        else -> toneForKind(kind)
    }
    val typeLabel = when {
        isStremio -> "Stremio addon"
        isKomikku -> "Komikku extension"
        isLnReader -> "LNReader plugin"
        else -> "Lorebox plugin"
    }
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(tone.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            isStremio -> Icons.Rounded.Movie
                            isKomikku -> Icons.Rounded.Extension
                            else -> iconForKind(kind)
                        },
                        contentDescription = null,
                        tint = tone,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = addon.name.ifBlank { addon.id },
                        style = MaterialTheme.typography.titleMedium,
                        color = Paper,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(typeLabel)
                            if (addon.version.isNotBlank()) append(" · v${addon.version}")
                            if (!isKomikku) {
                                append(" · ")
                                append(kind.plural)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (addon.description.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = addon.description,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = Paper.copy(alpha = 0.8f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp, end = 6.dp),
                )
            }
            if (!loadError.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.padding(start = 2.dp, end = 6.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Not working right now: $loadError",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = Muted.copy(alpha = 0.7f),
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = addon.url,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRemove) {
                    Text("Remove", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun HowCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = "How add-ons work",
                style = MaterialTheme.typography.titleMedium,
                color = Paper,
            )
            Spacer(Modifier.height(8.dp))
            HowPoint(
                title = "Nothing comes preinstalled",
                body = "The two store lists above load their public catalogs when you open this tab, and an extension or plugin is downloaded only when you tap Install. The extension catalog merges the public Keiyoushi and Yuzono repositories; the plugin catalog comes from the LNReader plugin repository. Both are third-party code, each written for the one website it names — install ones you trust.",
            )
            Spacer(Modifier.height(12.dp))
            HowPoint(
                title = "Komikku extensions",
                body = "Extensions are add-ons built for Komikku/Tachiyomi. Lorebox runs their browsing, search, title details, chapter lists and page images as comic sources. Custom source settings, filter sheets and captcha solving aren't available yet, and some sites may block apps or need an extension update.",
            )
            Spacer(Modifier.height(12.dp))
            HowPoint(
                title = "LNReader plugins",
                body = "These are JavaScript novel sources written for LNReader. Lorebox runs their catalogs, search, title details, chapter lists and chapter text on your device as novel sources. Plugins that need AES chapter decryption, an in-app browser check or protobuf/gRPC APIs aren't supported yet; a plugin that fails says why on screen.",
            )
            Spacer(Modifier.height(12.dp))
            HowPoint(
                title = "Stremio addons",
                body = "Use any addon's manifest.json address. Its titles appear directly on Home (and under All sources) and in Search; streams for a video show up as a picker. Direct HTTP(S) links and HLS (.m3u8) play inside Lorebox. Torrent and YouTube streams are listed but not played; web links open in your browser.",
            )
            Spacer(Modifier.height(12.dp))
            HowPoint(
                title = "Lorebox plugins",
                body = "A plugin is a small web server that follows the Lorebox plugin format (manifest.json plus browse, search, series and chapter endpoints). The format is documented in docs/PLUGINS.md and a runnable example lives in plugins/ in the source project.",
            )
            Spacer(Modifier.height(12.dp))
            HowPoint(
                title = "Trying the example on your computer",
                body = "Start the example plugin on a computer, then add http://10.0.2.2:8765 from the Android emulator, or http://<your computer's Wi-Fi address>:8765 from a phone on the same network.",
            )
        }
    }
}

@Composable
private fun HowPoint(title: String, body: String) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Ember),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = Paper,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = Muted,
            modifier = Modifier.padding(start = 11.dp),
        )
    }
}
