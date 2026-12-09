package cz.ptsndt.menu

import android.content.Intent
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.text.Normalizer
import java.util.Locale

private val PtsBlue = Color(0xFF075FA7)
private val PtsDark = Color(0xFF062C55)
private val StarGold = Color(0xFFF2A900)

private fun displayDate(value: String): String = runCatching {
    val source = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val target = SimpleDateFormat("EEEE d. M. yyyy", Locale("cs", "CZ"))
    target.format(requireNotNull(source.parse(value))).replaceFirstChar { it.titlecase(Locale("cs", "CZ")) }
}.getOrDefault(value)

private fun playBark(context: Context) {
    MediaPlayer.create(context, R.raw.dog_double_bark)?.apply {
        setOnCompletionListener { player -> player.release() }
        setOnErrorListener { player, _, _ ->
            player.release()
            true
        }
        start()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = PtsBlue, secondary = StarGold)) {
                var availableVersion by remember { mutableStateOf<Long?>(null) }
                LaunchedEffect(Unit) {
                    if (FirebaseApp.getApps(this@MainActivity).isNotEmpty()) {
                        val config = FirebaseRemoteConfig.getInstance()
                        config.fetchAndActivate().addOnCompleteListener(this@MainActivity) {
                            val latest = config.getLong("pts_menu_latest_version_code")
                            if (latest > BuildConfig.VERSION_CODE &&
                                latest > getPreferences(MODE_PRIVATE).getLong("dismissed_update", 0L)
                            ) {
                                availableVersion = latest
                            }
                        }
                    }
                }
                availableVersion?.let { latest ->
                    val dismiss = {
                        getPreferences(MODE_PRIVATE).edit().putLong("dismissed_update", latest).apply()
                        availableVersion = null
                    }
                    AlertDialog(
                        onDismissRequest = dismiss,
                        title = { Text("Nová verze PTS Menu") },
                        text = { Text("Aktualizaci stáhnete na GitHubu po přihlášení k účtu s přístupem k projektu.") },
                        confirmButton = {
                            TextButton(onClick = {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                                    "https://github.com/carbik007/PTS-Menu/releases/latest"
                                )))
                                availableVersion = null
                            }) { Text("Otevřít GitHub") }
                        },
                        dismissButton = {
                            TextButton(onClick = dismiss) { Text("Přeskočit tuto verzi") }
                        }
                    )
                }
                val vm: MenuViewModel = viewModel()
                val state by vm.state.collectAsStateWithLifecycle()
                val prefs = remember { getSharedPreferences("pts_menu", MODE_PRIVATE) }
                var largeText by remember { mutableStateOf(prefs.getBoolean("large_text", false)) }
                var randomRestaurantIds by remember {
                    mutableStateOf(
                        if (prefs.contains("random_restaurants")) prefs.getStringSet("random_restaurants", emptySet()).orEmpty().toSet()
                        else null
                    )
                }
                val systemDensity = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(systemDensity.density, systemDensity.fontScale * if (largeText) 1.5f else 1f)) {
                    MenuScreen(
                        state, vm::refresh, vm::previousDay, vm::nextDay, vm::setName, vm::toggle, vm::select,
                        vm::saveMessage, vm::deleteMessage,
                        largeText = largeText,
                        randomRestaurantIds = randomRestaurantIds,
                        saveRandomRestaurants = { ids ->
                            randomRestaurantIds = ids
                            prefs.edit().putStringSet("random_restaurants", ids).apply()
                        },
                        toggleLargeText = {
                            largeText = !largeText
                            prefs.edit().putBoolean("large_text", largeText).apply()
                            playBark(this@MainActivity)
                        }
                    ) { url ->
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MenuScreen(
    state: UiState,
    refresh: () -> Unit,
    previousDay: () -> Unit,
    nextDay: () -> Unit,
    setName: (String) -> Unit,
    toggle: (Restaurant, MenuItem) -> Unit,
    select: (Restaurant, MenuItem) -> Unit,
    saveMessage: (String) -> Unit,
    deleteMessage: () -> Unit,
    largeText: Boolean,
    randomRestaurantIds: Set<String>?,
    saveRandomRestaurants: (Set<String>) -> Unit,
    toggleLargeText: () -> Unit,
    openUrl: (String) -> Unit
) {
    var showName by remember(state.userName) { mutableStateOf(state.userName.isBlank()) }
    var highlightedSelection by remember { mutableStateOf<String?>(null) }
    var randomChoice by remember { mutableStateOf<Pair<Restaurant, MenuItem>?>(null) }
    var showRandomSettings by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(highlightedSelection) {
        if (highlightedSelection != null) {
            delay(3500)
            highlightedSelection = null
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("PTS Menu", fontWeight = FontWeight.Black)
                        Text("${state.userName.ifBlank { "Vyberte své jméno" }} · v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PtsDark, titleContentColor = Color.White, actionIconContentColor = Color.White),
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(40.dp).combinedClickable(
                                enabled = state.menu != null,
                                onClick = {
                                if (state.userName.isBlank()) showName = true
                                else randomChoice = randomMenuChoice(state, randomRestaurantIds)
                                },
                                onLongClick = { showRandomSettings = true }
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_random_dice),
                                contentDescription = "Náhodně vybrat jídlo; dlouhým podržením otevřít nastavení",
                                modifier = Modifier.size(30.dp),
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = toggleLargeText, modifier = Modifier.size(40.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_guide_dog),
                                contentDescription = if (largeText) "Vypnout velké písmo" else "Zapnout velké písmo",
                                modifier = Modifier.size(31.dp),
                                tint = if (largeText) StarGold else Color.White
                            )
                        }
                    }
                    TextButton(onClick = { showName = true }) { Text("JMÉNO", color = Color.White) }
                    IconButton(onClick = refresh) { Icon(Icons.Default.Refresh, "Obnovit") }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading && state.menu == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.menu != null -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            if (state.dayOffset == 0) "Dnešní menu · ${displayDate(state.menu.date)}"
                            else "Menu vybraného dne · ${displayDate(state.menu.date)}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black
                        )
                        Text("Klepnutím na hvězdičku označte, co se vám líbí.", color = Color.DarkGray)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            OutlinedButton(onClick = previousDay, enabled = state.dayOffset > 0 && !state.loading) { Text("Předchozí den") }
                            Button(onClick = nextDay, enabled = !state.loading) { Text("Další den") }
                        }
                    }
                    item {
                        MatchSummary(state)
                    }
                    item {
                        SelectionSummary(state) { selection ->
                            val restaurantIndex = state.menu.restaurants.indexOfFirst { it.id == selection.restaurantId }
                            if (restaurantIndex >= 0) {
                                highlightedSelection = selectionKey(selection.restaurantId, selection.itemId, selection.userId)
                                scope.launch { listState.animateScrollToItem(5 + restaurantIndex) }
                            }
                        }
                    }
                    item {
                        MessageBoard(state, saveMessage, deleteMessage)
                    }
                    item {
                        state.error?.let { message -> AssistChip(onClick = {}, label = { Text(message) }) }
                    }
                    items(state.menu.restaurants, key = { it.id }) { restaurant ->
                        RestaurantCard(restaurant, state, highlightedSelection, toggle, openUrl)
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
                else -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error ?: "Menu není dostupné")
                    Button(onClick = refresh) { Text("Zkusit znovu") }
                }
            }
        }
    }
    if (showName) NameDialog(state.userName, { showName = false }, { setName(it); showName = false })
    randomChoice?.let { (restaurant, item) ->
        RandomChoiceDialog(
            restaurant = restaurant,
            item = item,
            dismiss = { randomChoice = null },
            accept = {
                select(restaurant, item)
                randomChoice = null
            },
            reject = { randomChoice = randomMenuChoice(state, randomRestaurantIds, item.id) }
        )
    }
    if (showRandomSettings) {
        RandomSettingsDialog(
            restaurants = state.menu?.restaurants.orEmpty(),
            initialSelection = randomRestaurantIds,
            dismiss = { showRandomSettings = false },
            save = {
                saveRandomRestaurants(it)
                showRandomSettings = false
            }
        )
    }
}

@Composable
private fun MessageBoard(
    state: UiState,
    saveMessage: (String) -> Unit,
    deleteMessage: () -> Unit
) {
    val ownMessage = state.messages.firstOrNull { it.userId == state.userId }
    var editing by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF4F8F1)),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Vzkazy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PtsDark)
            if (state.messages.isEmpty()) {
                Text("Zatím zde není žádný vzkaz.", color = Color.DarkGray, style = MaterialTheme.typography.bodySmall)
            } else {
                state.messages.sortedWith(compareByDescending<Message> { it.updatedAt }.thenBy { it.userName }).forEach { message ->
                    Surface(color = Color.White, shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("${message.userName} píše:", fontWeight = FontWeight.Bold, color = PtsBlue, modifier = Modifier.weight(1f))
                                if (message.userId == state.userId) {
                                    IconButton(onClick = { editing = true }, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Default.Edit, "Upravit můj vzkaz", tint = PtsBlue)
                                    }
                                    IconButton(onClick = { confirmingDelete = true }, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Default.Delete, "Smazat můj vzkaz", tint = Color(0xFFC62828))
                                    }
                                }
                            }
                            Text(message.text, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
            Button(
                onClick = { editing = true },
                enabled = state.firebaseReady && state.userName.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Edit, null)
                Spacer(Modifier.width(8.dp))
                Text(if (ownMessage == null) "NAPSAT VZKAZ" else "UPRAVIT MŮJ VZKAZ")
            }
        }
    }

    if (editing) {
        MessageDialog(
            initialText = ownMessage?.text.orEmpty(),
            dismiss = { editing = false },
            save = {
                saveMessage(it)
                editing = false
            }
        )
    }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Smazat vzkaz?") },
            text = { Text("Vzkaz se okamžitě přestane zobrazovat všem uživatelům.") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteMessage()
                        confirmingDelete = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828))
                ) { Text("SMAZAT") }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("ZRUŠIT") } }
        )
    }
}

@Composable
private fun MessageDialog(initialText: String, dismiss: () -> Unit, save: (String) -> Unit) {
    var value by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (initialText.isBlank()) "Nový vzkaz" else "Upravit vzkaz", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Váš vzkaz") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 12
            )
        },
        confirmButton = { Button(onClick = { save(value) }, enabled = value.isNotBlank()) { Text("ULOŽIT") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("ZRUŠIT") } }
    )
}

private fun MenuItem.isSoup(): Boolean {
    val normalized = Normalizer.normalize(name.lowercase(Locale("cs", "CZ")), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
    val soupWords = listOf(
        "polev", "vyvar", "cesneck", "bramborack", "kyselic", "kulajd",
        "zelack", "drstk", "gulasov", "frankfurt", "bujon"
    )
    return soupWords.any { it in normalized }
}

private fun randomMenuChoice(
    state: UiState,
    includedRestaurantIds: Set<String>?,
    excludedItemId: String? = null
): Pair<Restaurant, MenuItem>? {
    val all = state.menu?.restaurants.orEmpty()
        .filter { includedRestaurantIds == null || it.id in includedRestaurantIds }
        .flatMap { restaurant ->
        restaurant.items.filter { it.selectable && !it.isSoup() }.map { restaurant to it }
    }
    val candidates = if (all.size > 1 && excludedItemId != null) all.filterNot { it.second.id == excludedItemId } else all
    return candidates.randomOrNull()
}

@Composable
private fun RandomSettingsDialog(
    restaurants: List<Restaurant>,
    initialSelection: Set<String>?,
    dismiss: () -> Unit,
    save: (Set<String>) -> Unit
) {
    val allIds = remember(restaurants) { restaurants.map { it.id }.toSet() }
    var selected by remember(restaurants, initialSelection) { mutableStateOf(initialSelection ?: allIds) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Restaurace v náhodném výběru", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(Modifier.heightIn(max = 430.dp)) {
                items(restaurants, key = { it.id }) { restaurant ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            selected = if (restaurant.id in selected) selected - restaurant.id else selected + restaurant.id
                        }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = restaurant.id in selected,
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + restaurant.id else selected - restaurant.id
                            }
                        )
                        Text(restaurant.name, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { save(selected) }, enabled = selected.isNotEmpty()) { Text("ULOŽIT") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("ZRUŠIT") } }
    )
}

@Composable
private fun RandomChoiceDialog(
    restaurant: Restaurant,
    item: MenuItem,
    dismiss: () -> Unit,
    accept: () -> Unit,
    reject: () -> Unit
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Náhodný výběr", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = dismiss) { Icon(Icons.Default.Close, "Zavřít") }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(restaurant.name, color = PtsBlue, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(item.name, style = MaterialTheme.typography.bodyLarge)
                item.price?.let { Text(it, color = PtsBlue, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = accept,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(28.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("SOUHLASÍM", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = reject,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp)
                ) {
                    Icon(Icons.Default.Close, null, Modifier.size(28.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("NESOUHLASÍM", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {}
    )
}

private fun selectionKey(restaurantId: String, itemId: String, userId: String) = "$restaurantId|$itemId|$userId"

@Composable
private fun MatchSummary(state: UiState) {
    val menu = state.menu ?: return
    val restaurants = remember(menu) { menu.restaurants.associateBy { it.id } }
    val selectableItems = remember(menu) {
        menu.restaurants.flatMap { restaurant -> restaurant.items.filter { it.selectable }.map { restaurant.id to it.id } }.toSet()
    }
    val matches = state.selections
        .filter { (it.restaurantId to it.itemId) in selectableItems }
        .groupBy { it.restaurantId }
        .map { (restaurantId, selections) ->
            Triple(restaurantId, restaurants[restaurantId]?.name ?: restaurantId, selections.map { it.userId }.distinct().size)
        }
        .filter { it.third >= 2 }
        .sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second })

    Card(
        colors = CardDefaults.cardColors(containerColor = if (matches.isEmpty()) Color(0xFFF7F7F7) else Color(0xFFFFF3CD)),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Shoda restaurací", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PtsDark)
            if (matches.isEmpty()) {
                Text("Zatím se alespoň dva lidé neshodli na stejné restauraci.", style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
            } else {
                matches.forEachIndexed { index, (_, name, count) ->
                    Text(
                        "${if (index == 0) "★ " else ""}$name – $count ${if (count in 2..4) "lidé" else "lidí"}",
                        fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium,
                        color = if (index == 0) Color(0xFF7A5200) else PtsDark
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionSummary(state: UiState, onSelectionClick: (Selection) -> Unit) {
    val menu = state.menu ?: return
    val restaurants = remember(menu) { menu.restaurants.associateBy { it.id } }
    val selectableItems = remember(menu) {
        menu.restaurants.flatMap { restaurant -> restaurant.items.filter { it.selectable }.map { restaurant.id to it.id } }.toSet()
    }
    val selections = state.selections
        .filter { (it.restaurantId to it.itemId) in selectableItems }
        .sortedWith(compareBy<Selection> { it.userName.lowercase() }.thenBy { it.restaurantId }.thenBy { it.itemName })
    var expandedGroups by remember { mutableStateOf(emptySet<String>()) }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF2F7FC)),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Dnešní výběry", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PtsDark)
            if (selections.isEmpty()) {
                Text("Zatím nikdo nic neoznačil.", color = Color.DarkGray, style = MaterialTheme.typography.bodySmall)
            } else {
                selections.groupBy { "${it.userId}|${it.restaurantId}" }.forEach { (groupKey, userSelections) ->
                    val first = userSelections.first()
                    val restaurantName = restaurants[first.restaurantId]?.name ?: first.restaurantId
                    val expanded = groupKey in expandedGroups
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                expandedGroups = if (expanded) expandedGroups - groupKey else expandedGroups + groupKey
                            }.padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("★", color = StarGold, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
                            Text(first.userName, fontWeight = FontWeight.Bold)
                            Text(" – $restaurantName", color = PtsDark, modifier = Modifier.weight(1f))
                            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "Skrýt výběr" else "Ukázat výběr")
                        }
                        if (expanded) userSelections.forEach { selection ->
                            Text(
                                "• ${selection.itemName}",
                                modifier = Modifier.fillMaxWidth().clickable { onSelectionClick(selection) }.padding(start = 30.dp, top = 4.dp, bottom = 5.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = PtsBlue
                            )
                        }
                    }
                }
                Text("Rozbalte jméno a klepnutím na jídlo přejděte k nabídce.", style = MaterialTheme.typography.labelSmall, color = Color.DarkGray)
            }
        }
    }
}

@Composable
private fun RestaurantCard(
    restaurant: Restaurant,
    state: UiState,
    highlightedSelection: String?,
    toggle: (Restaurant, MenuItem) -> Unit,
    openUrl: (String) -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(2.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(restaurant.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(restaurant.address, style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
                }
                Text(restaurant.distance, color = PtsBlue, fontWeight = FontWeight.Bold)
            }
            restaurant.note?.let { Text(it, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = PtsDark) }
            if (restaurant.items.isEmpty()) Text("Dnešní nabídku se nepodařilo načíst.", Modifier.padding(vertical = 14.dp))
            restaurant.items.forEach { item ->
                val votes = state.selections.filter { it.restaurantId == restaurant.id && it.itemId == item.id }
                val mine = votes.any { it.userId == state.userId }
                HorizontalDivider(Modifier.padding(top = 10.dp), color = Color(0xFFE6EAF0))
                val highlighted = votes.any { selectionKey(restaurant.id, item.id, it.userId) == highlightedSelection }
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (highlighted) Color(0xFFFFF3CD) else Color.Transparent)
                        .padding(top = 10.dp, start = if (highlighted) 8.dp else 0.dp, bottom = if (highlighted) 8.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium)
                        item.price?.let { Text(it, color = PtsBlue, fontWeight = FontWeight.Bold) }
                        if (item.selectable && votes.isNotEmpty()) Text("★ ${votes.map { it.userName }.distinct().joinToString(", ")}", color = Color(0xFF8A6200), style = MaterialTheme.typography.bodySmall)
                    }
                    if (item.selectable) {
                        IconButton(onClick = { toggle(restaurant, item) }, enabled = state.firebaseReady && state.userName.isNotBlank()) {
                            Icon(if (mine) Icons.Filled.Star else Icons.Outlined.StarBorder, "Označit", tint = if (mine) StarGold else Color.Gray)
                        }
                    }
                }
            }
            TextButton(onClick = { openUrl(restaurant.sourceUrl) }, modifier = Modifier.align(Alignment.End)) {
                Text("Původní nabídka"); Spacer(Modifier.width(6.dp)); Icon(Icons.Default.OpenInNew, null, Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun NameDialog(current: String, dismiss: () -> Unit, save: (String) -> Unit) {
    var value by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = { if (current.isNotBlank()) dismiss() },
        title = { Text("Vaše jméno") },
        text = { OutlinedTextField(value, { value = it.take(30) }, label = { Text("Jméno viditelné u hvězdičky") }, singleLine = true) },
        confirmButton = { Button(onClick = { save(value) }, enabled = value.trim().isNotBlank()) { Text("Uložit") } },
        dismissButton = { if (current.isNotBlank()) TextButton(onClick = dismiss) { Text("Zrušit") } }
    )
}
