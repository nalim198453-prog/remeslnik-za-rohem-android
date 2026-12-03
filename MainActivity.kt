
package cz.remeslnikzarohem.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import cz.remeslnikzarohem.app.network.*
import cz.remeslnikzarohem.app.sync.AppUpdater
import cz.remeslnikzarohem.app.sync.PortalSyncWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private val BrandGreen = Color(0xFF16A34A)
private val BrandDarkGreen = Color(0xFF15803D)
private val BrandBg = Color(0xFFF8FAFC)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val syncWork =
            PeriodicWorkRequestBuilder<PortalSyncWorker>(
                15,
                TimeUnit.MINUTES
            ).build()

        WorkManager.getInstance(applicationContext)
            .enqueueUniquePeriodicWork(
                "rzr_portal_sync",
                ExistingPeriodicWorkPolicy.UPDATE,
                syncWork
            )

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = BrandGreen,
                    secondary = BrandDarkGreen,
                    background = BrandBg
                )
            ) {
                PortalNativeApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortalNativeApp() {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val api = remember {
        PortalApi.create()
    }

    val prefs = remember {
        context.getSharedPreferences(
            "rzr_auth",
            Context.MODE_PRIVATE
        )
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

            if (!granted) {
                notifLauncher.launch(
                    Manifest.permission.POST_NOTIFICATIONS
                )
            }
        }
    }

    var token by remember {
        mutableStateOf(
            prefs.getString("bearer_token", null)
        )
    }

    var selectedMarket by remember {
        mutableStateOf(
            prefs.getString("selected_market", "cz") ?: "cz"
        )
    }

    var skEnabled by remember {
        mutableStateOf(false)
    }

    var activeTab by remember {
        mutableIntStateOf(0)
    }

    var searchQuery by remember {
        mutableStateOf("")
    }

    var categories by remember {
        mutableStateOf<List<CategoryDto>>(emptyList())
    }

    var towns by remember {
        mutableStateOf<List<TownDto>>(emptyList())
    }

    var requests by remember {
        mutableStateOf<List<RequestItemDto>>(emptyList())
    }

    var tradespeople by remember {
        mutableStateOf<List<TradespersonDto>>(emptyList())
    }

    var selectedRequest by remember {
        mutableStateOf<RequestItemDto?>(null)
    }

    var appVersionInfo by remember {
        mutableStateOf<AppVersionResponse?>(null)
    }

    var lastSyncLabel by remember {
        mutableStateOf("Synchronizuji...")
    }

    var me by remember {
        mutableStateOf<MeDto?>(null)
    }

    val isSk = selectedMarket == "sk" && skEnabled

    suspend fun syncAll() {

        try {

            val authHeader = token?.let {
                "Bearer $it"
            }

            val boot = api.getBootstrap(
                auth = authHeader,
                market = selectedMarket
            )

            skEnabled = boot.sk_enabled

            if (!boot.sk_enabled && selectedMarket == "sk") {

                selectedMarket = "cz"

                prefs.edit()
                    .putString("selected_market", "cz")
                    .apply()
            }

            val effectiveMarket =
                if (boot.sk_enabled) boot.market else "cz"

            categories = boot.categories
            towns = boot.towns
            me = boot.me

            val newRequests = api.getRequests(
                market = effectiveMarket,
                query = searchQuery.trim().ifBlank { null }
            )

            requests = newRequests.requests

            val newTradespeople = api.getTradespeople(
                market = effectiveMarket
            )

            tradespeople = newTradespeople.tradespeople

            appVersionInfo = api.getAppVersion(
                market = effectiveMarket
            )

            lastSyncLabel =
                if (effectiveMarket == "sk") {
                    "SK portál • Live (${requests.size} dopytov)"
                } else {
                    "CZ portál • Živě (${requests.size} poptávek)"
                }

        } catch (_: Exception) {

            lastSyncLabel =
                if (isSk) {
                    "Offline / chyba spojenia"
                } else {
                    "Offline / chyba spojení"
                }
        }
    }

    // Synchronizace při změně účtu, trhu nebo hledaného výrazu.
    // Pravidelné obnovení dat každých 25 sekund.

    LaunchedEffect(token, selectedMarket, searchQuery) {

        while (true) {

            syncAll()

            delay(25_000)
        }
    }

    Scaffold(

        topBar = {

            TopAppBar(

                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandGreen,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),

                title = {

                    Column {

                        Text(
                            text = if (isSk) {
                                "Remeselník za rohom"
                            } else {
                                "Řemeslník za rohem"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )

                        Text(
                            lastSyncLabel,
                            fontSize = 11.sp,
                            color = Color(0xFFDCFCE7)
                        )
                    }
                },

                actions = {

                    if (skEnabled) {

                        Row(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .background(
                                    Color(0x33000000),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {

                            listOf("cz", "sk").forEach { code ->

                                val active = selectedMarket == code

                                Surface(
                                    color = if (active) {
                                        Color.White
                                    } else {
                                        Color.Transparent
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.clickable {

                                        selectedMarket = code
                                        selectedRequest = null

                                        prefs.edit()
                                            .putString("selected_market", code)
                                            .apply()
                                    }
                                ) {

                                    Text(
                                        text = code.uppercase(),
                                        color = if (active) {
                                            BrandDarkGreen
                                        } else {
                                            Color.White
                                        },
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(
                                            horizontal = 8.dp,
                                            vertical = 4.dp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            scope.launch {
                                syncAll()
                            }
                        }
                    ) {

                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = if (isSk) {
                                "Synchronizovať teraz"
                            } else {
                                "Synchronizovat nyní"
                            }
                        )
                    }
                }
            )
        },

        bottomBar = {

            NavigationBar(
                containerColor = Color.White
            ) {

                NavigationBarItem(
                    selected = activeTab == 0,
                    onClick = {
                        selectedRequest = null
                        activeTab = 0
                    },
                    icon = {
                        Icon(
                            Icons.AutoMirrored.Filled.List,
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(if (isSk) "Dopyty" else "Poptávky")
                    }
                )

                NavigationBarItem(
                    selected = activeTab == 1,
                    onClick = {
                        selectedRequest = null
                        activeTab = 1
                    },
                    icon = {
                        Icon(
                            Icons.Default.AddCircle,
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(if (isSk) "Zadať" else "Zadat")
                    }
                )

                NavigationBarItem(
                    selected = activeTab == 2,
                    onClick = {
                        selectedRequest = null
                        activeTab = 2
                    },
                    icon = {
                        Icon(
                            Icons.Default.Build,
                            contentDescription = null
                        )
                    },
                    label = {
                        Text(if (isSk) "Remeselníci" else "Řemeslníci")
                    }
                )

                NavigationBarItem(
                    selected = activeTab == 3,
                    onClick = {
                        selectedRequest = null
                        activeTab = 3
                    },
                    icon = {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null
                        )
                    },
                    label = {
                        Text("Účet")
                    }
                )
            }
        }

    ) { padding ->

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BrandBg)
                .padding(padding)
        ) {

            if (selectedRequest != null) {

                RequestDetailNativeScreen(
                    requestId = selectedRequest!!.id,
                    token = token,
                    isSk = isSk,
                    api = api,
                    onBack = {

                        selectedRequest = null

                        scope.launch {
                            syncAll()
                        }
                    }
                )

            } else {

                when (activeTab) {

                    0 -> RequestsListNativeScreen(
                        items = requests,
                        searchQuery = searchQuery,
                        isSk = isSk,
                        onSearchChange = {
                            searchQuery = it
                        },
                        onSelect = {
                            selectedRequest = it
                        }
                    )

                    1 -> CreateRequestNativeScreen(
                        market = if (isSk) "sk" else "cz",
                        isSk = isSk,
                        categories = categories,
                        towns = towns,
                        api = api
                    ) {

                        scope.launch {
                            syncAll()
                        }

                        activeTab = 0
                    }

                    2 -> TradespeopleNativeScreen(
                        tradespeople,
                        isSk
                    )

                    3 -> AccountAndUpdateNativeScreen(
                        me = me,
                        token = token,
                        isSk = isSk,
                        appVersion = appVersionInfo,
                        api = api,

                        onLoggedIn = { newToken ->

                            prefs.edit()
                                .putString("bearer_token", newToken)
                                .apply()

                            token = newToken
                        },

                        onLogout = {

                            prefs.edit()
                                .remove("bearer_token")
                                .apply()

                            token = null
                            me = null
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun RequestsListNativeScreen(
    items: List<RequestItemDto>,
    searchQuery: String,
    isSk: Boolean,
    onSearchChange: (String) -> Unit,
    onSelect: (RequestItemDto) -> Unit
) {

    val q = searchQuery.trim().lowercase()

    val filtered = remember(items, q) {

        if (q.isEmpty()) {
            items
        } else {

            items.filter {

                it.title.lowercase().contains(q) ||
                    it.description.lowercase().contains(q) ||
                    it.town_name_snapshot.lowercase().contains(q) ||
                    it.category_name_snapshot.lowercase().contains(q)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,

            leadingIcon = {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null
                )
            },

            trailingIcon = {

                if (searchQuery.isNotEmpty()) {

                    IconButton(
                        onClick = {
                            onSearchChange("")
                        }
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = null
                        )
                    }
                }
            },

            placeholder = {
                Text(
                    if (isSk) {
                        "Hľadať dopyt, mesto, odbor..."
                    } else {
                        "Hledat poptávku, město, obor..."
                    }
                )
            },

            singleLine = true,

            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 16.dp,
                    vertical = 10.dp
                ),

            shape = RoundedCornerShape(14.dp)
        )

        if (filtered.isEmpty()) {

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {

                Text(
                    text = if (isSk) {
                        "Žiadne dopyty nezodpovedajú filtru."
                    } else {
                        "Žádné poptávky neodpovídají filtru."
                    },
                    color = Color(0xFF64748B)
                )
            }

        } else {

            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                items(
                    filtered,
                    key = { it.id }
                ) { req ->

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(req)
                            },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White
                        )
                    ) {

                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {

                                Text(
                                    req.category_name_snapshot,
                                    color = BrandDarkGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )

                                Text(
                                    req.town_name_snapshot,
                                    color = Color.Gray,
                                    fontSize = 12.sp
                                )
                            }

                            Spacer(Modifier.height(6.dp))

                            Text(
                                req.title,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )

                            Spacer(Modifier.height(4.dp))

                            Text(
                                req.description,
                                maxLines = 2,
                                fontSize = 13.sp,
                                color = Color(0xFF475569)
                            )

                            Spacer(Modifier.height(8.dp))

                            Text(
                                text =
                                    (if (isSk) "Reakcie" else "Reakce") +
                                        ": ${req.offers_count}/${req.max_offers} • ${req.desired_timeline}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BrandGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RequestDetailNativeScreen(
    requestId: Int,
    token: String?,
    isSk: Boolean,
    api: PortalApi,
    onBack: () -> Unit
) {

    val scope = rememberCoroutineScope()

    var detail by remember {
        mutableStateOf<RequestItemDto?>(null)
    }

    var loading by remember {
        mutableStateOf(true)
    }

    var offerMsg by remember {
        mutableStateOf("")
    }

    var offerPrice by remember {
        mutableStateOf("")
    }

    var offerTimeline by remember {
        mutableStateOf(
            if (isSk) "Do 14 dní" else "Do 14 dnů"
        )
    }

    var feedback by remember {
        mutableStateOf<String?>(null)
    }

    var sending by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(requestId, token) {

        loading = true
        detail = null

        try {

            detail = api.getRequestDetail(
                requestId,
                token?.let { "Bearer $it" }
            )

        } catch (_: Exception) {

            feedback = if (isSk) {
                "Nepodarilo sa načítať dopyt."
            } else {
                "Nepodařilo se načíst poptávku."
            }

        } finally {

            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {

        TextButton(
            onClick = onBack
        ) {

            Text(
                if (isSk) {
                    "← Späť na dopyty"
                } else {
                    "← Zpět na poptávky"
                }
            )
        }

        if (loading) {

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {

                CircularProgressIndicator(
                    color = BrandGreen
                )
            }
        }

        feedback?.let {

            Text(
                it,
                color = Color(0xFFDC2626),
                fontWeight = FontWeight.Bold
            )
        }

        detail?.let { d ->

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) {

                Column(
                    modifier = Modifier.padding(16.dp)
                ) {

                    Text(
                        "${d.category_name_snapshot} • ${d.town_name_snapshot}",
                        color = BrandDarkGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        d.title,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        d.description,
                        fontSize = 14.sp,
                        color = Color(0xFF334155)
                    )

                    Spacer(Modifier.height(12.dp))

                    if (
                        d.can_see_contact == true &&
                        d.customer_contact != null
                    ) {

                        Surface(
                            color = Color(0xFFF0FDF4),
                            shape = RoundedCornerShape(12.dp)
                        ) {

                            Column(
                                modifier = Modifier
                                    .padding(12.dp)
                                    .fillMaxWidth()
                            ) {

                                Text(
                                    if (isSk) {
                                        "Kontakt na zákazníka"
                                    } else {
                                        "Kontakt na zákazníka"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    color = BrandDarkGreen
                                )

                                Text(
                                    "${d.customer_contact.name} • ${d.customer_contact.phone}"
                                )

                                Text(
                                    d.customer_contact.email,
                                    fontSize = 13.sp
                                )
                            }
                        }

                    } else {

                        Text(
                            if (isSk) {
                                "Kontakt vidí iba prihlásený schválený remeselník v odbore."
                            } else {
                                "Kontakt vidí pouze přihlášený schválený řemeslník v oboru."
                            },
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }
            }

            if (
                token != null &&
                d.status != "locked"
            ) {

                Spacer(Modifier.height(16.dp))

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {

                        Text(
                            if (isSk) {
                                "Poslať reakciu zákazníkovi"
                            } else {
                                "Poslat reakci zákazníkovi"
                            },
                            fontWeight = FontWeight.Bold
                        )

                        OutlinedTextField(
                            value = offerMsg,
                            onValueChange = {
                                offerMsg = it
                            },
                            label = {
                                Text(
                                    if (isSk) "Správa *" else "Zpráva *"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = offerPrice,
                            onValueChange = {
                                offerPrice = it
                            },
                            label = {
                                Text(
                                    if (isSk) {
                                        "Orientačná cena (€)"
                                    } else {
                                        "Orientační cena (Kč)"
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = offerTimeline,
                            onValueChange = {
                                offerTimeline = it
                            },
                            label = {
                                Text(
                                    if (isSk) {
                                        "Termín realizácie *"
                                    } else {
                                        "Termín realizace *"
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        feedback?.let {

                            Text(
                                it,
                                color = BrandDarkGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Button(
                            enabled = !sending,
                            onClick = {

                                if (
                                    offerMsg.isBlank() ||
                                    offerTimeline.isBlank()
                                ) {

                                    feedback = if (isSk) {
                                        "Vyplňte správu a termín."
                                    } else {
                                        "Vyplňte zprávu a termín."
                                    }

                                    return@Button
                                }

                                val price = offerPrice
                                    .trim()
                                    .replace(',', '.')
                                    .toDoubleOrNull()

                                if (
                                    offerPrice.isNotBlank() &&
                                    (price == null || price < 0)
                                ) {

                                    feedback = if (isSk) {
                                        "Zadajte platnú cenu."
                                    } else {
                                        "Zadejte platnou cenu."
                                    }

                                    return@Button
                                }

                                sending = true
                                feedback = null

                                scope.launch {

                                    try {

                                        val res = api.sendOffer(
                                            d.id,
                                            "Bearer $token",
                                            OfferPayload(
                                                offerMsg.trim(),
                                                price ?: 0.0,
                                                offerTimeline.trim()
                                            )
                                        )

                                        feedback =
                                            res.message
                                                ?: res.error
                                                ?: if (isSk) {
                                                    "Odoslané"
                                                } else {
                                                    "Odesláno"
                                                }

                                    } catch (_: Exception) {

                                        feedback = if (isSk) {
                                            "Chyba odoslania reakcie."
                                        } else {
                                            "Chyba odeslání reakce."
                                        }

                                    } finally {

                                        sending = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {

                            if (sending) {

                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )

                            } else {

                                Text(
                                    if (isSk) {
                                        "Odoslať reakciu"
                                    } else {
                                        "Odeslat reakci"
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateRequestNativeScreen(
    market: String,
    isSk: Boolean,
    categories: List<CategoryDto>,
    towns: List<TownDto>,
    api: PortalApi,
    onDone: () -> Unit
) {

    val scope = rememberCoroutineScope()

    val timelines = remember(isSk) {

        if (isSk) {

            listOf(
                "Ihneď / urgentne",
                "Do 7 dní",
                "Do 14 dní",
                "Do 1 mesiaca",
                "Podľa dohody"
            )

        } else {

            listOf(
                "Ihned / urgentně",
                "Do 7 dnů",
                "Do 14 dnů",
                "Do 1 měsíce",
                "Dle dohody"
            )
        }
    }

    var title by remember {
        mutableStateOf("")
    }

    var desc by remember {
        mutableStateOf("")
    }

    var selectedCategory by remember(categories) {
        mutableStateOf(categories.firstOrNull())
    }

    var selectedTown by remember(towns) {
        mutableStateOf(towns.firstOrNull())
    }

    var selectedTimeline by remember(isSk) {
        mutableStateOf(timelines[2])
    }

    var catExpanded by remember {
        mutableStateOf(false)
    }

    var townExpanded by remember {
        mutableStateOf(false)
    }

    var timeExpanded by remember {
        mutableStateOf(false)
    }

    var name by remember {
        mutableStateOf("")
    }

    var email by remember {
        mutableStateOf("")
    }

    var phone by remember {
        mutableStateOf("")
    }

    var status by remember {
        mutableStateOf<String?>(null)
    }

    var isError by remember {
        mutableStateOf(false)
    }

    var submitting by remember {
        mutableStateOf(false)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        Text(
            if (isSk) {
                "Zadať dopyt ZADARMO"
            } else {
                "Zadat poptávku ZDARMA"
            },
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp
        )

        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
            },
            label = {
                Text(
                    if (isSk) "Čo potrebujete? *" else "Co potřebujete? *"
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = desc,
            onValueChange = {
                desc = it
            },
            label = {
                Text(
                    if (isSk) "Popis práce *" else "Popis práce *"
                )
            },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )

        ExposedDropdownMenuBox(
            expanded = catExpanded,
            onExpandedChange = {
                catExpanded = !catExpanded
            }
        ) {

            OutlinedTextField(
                value = selectedCategory?.name ?: "",
                onValueChange = {},
                readOnly = true,
                label = {
                    Text(
                        if (isSk) {
                            "Kategória remesla *"
                        } else {
                            "Kategorie řemesla *"
                        }
                    )
                },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(
                        expanded = catExpanded
                    )
                },
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = catExpanded,
                onDismissRequest = {
                    catExpanded = false
                }
            ) {

                categories.forEach { cat ->

                    DropdownMenuItem(
                        text = {
                            Text(cat.name)
                        },
                        onClick = {

                            selectedCategory = cat
                            catExpanded = false
                        }
                    )
                }
            }
        }

        ExposedDropdownMenuBox(
            expanded = townExpanded,
            onExpandedChange = {
                townExpanded = !townExpanded
            }
        ) {

            OutlinedTextField(
                value = selectedTown?.name ?: "",
                onValueChange = {},
                readOnly = true,
                label = {
                    Text(
                        if (isSk) {
                            "Mesto / lokalita *"
                        } else {
                            "Město / lokalita *"
                        }
                    )
                },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(
                        expanded = townExpanded
                    )
                },
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = townExpanded,
                onDismissRequest = {
                    townExpanded = false
                }
            ) {

                towns.forEach { tw ->

                    DropdownMenuItem(
                        text = {
                            Text(tw.name)
                        },
                        onClick = {

                            selectedTown = tw
                            townExpanded = false
                        }
                    )
                }
            }
        }

        ExposedDropdownMenuBox(
            expanded = timeExpanded,
            onExpandedChange = {
                timeExpanded = !timeExpanded
            }
        ) {

            OutlinedTextField(
                value = selectedTimeline,
                onValueChange = {},
                readOnly = true,
                label = {
                    Text(
                        if (isSk) {
                            "Požadovaný termín"
                        } else {
                            "Požadovaný termín"
                        }
                    )
                },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(
                        expanded = timeExpanded
                    )
                },
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = timeExpanded,
                onDismissRequest = {
                    timeExpanded = false
                }
            ) {

                timelines.forEach { tl ->

                    DropdownMenuItem(
                        text = {
                            Text(tl)
                        },
                        onClick = {

                            selectedTimeline = tl
                            timeExpanded = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
            },
            label = {
                Text(
                    if (isSk) "Vaše meno *" else "Vaše jméno *"
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
            },
            label = {
                Text("E-mail *")
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = phone,
            onValueChange = {
                phone = it
            },
            label = {
                Text(
                    if (isSk) "Telefón *" else "Telefon *"
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        status?.let {

            Text(
                text = it,
                color = if (isError) {
                    Color(0xFFDC2626)
                } else {
                    BrandDarkGreen
                },
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            enabled = !submitting,
            onClick = {

                val catId = selectedCategory?.id ?: 0
                val townId = selectedTown?.id ?: 0

                if (
                    title.isBlank() ||
                    desc.isBlank() ||
                    name.isBlank() ||
                    !email.contains("@") ||
                    phone.isBlank() ||
                    catId <= 0 ||
                    townId <= 0
                ) {

                    isError = true

                    status = if (isSk) {
                        "Vyplňte prosím všetky povinné polia vrátane popisu, kategórie a mesta."
                    } else {
                        "Vyplňte prosím všechna povinná pole včetně popisu, kategorie a města."
                    }

                    return@Button
                }

                submitting = true
                isError = false
                status = null

                scope.launch {

                    try {

                        val res = api.createRequest(
                            CreateRequestPayload(
                                market = market,
                                title = title.trim(),
                                description = desc.trim(),
                                category_id = catId,
                                town_id = townId,
                                desired_timeline = selectedTimeline,
                                customer_name = name.trim(),
                                customer_email = email.trim(),
                                customer_phone = phone.trim()
                            ),
                            market = market
                        )

                        isError = !res.ok

                        status =
                            res.message
                                ?: res.error
                                ?: if (res.ok) {
                                    if (isSk) {
                                        "Dopyt bol úspešne odoslaný."
                                    } else {
                                        "Poptávka byla úspěšně odeslána."
                                    }
                                } else {
                                    if (isSk) {
                                        "Dopyt sa nepodarilo odoslať."
                                    } else {
                                        "Poptávku se nepodařilo odeslat."
                                    }
                                }

                        if (res.ok) {
                            onDone()
                        }

                    } catch (_: Exception) {

                        isError = true

                        status = if (isSk) {
                            "Nepodarilo sa odoslať dopyt. Skúste to znova."
                        } else {
                            "Nepodařilo se odeslat poptávku. Zkuste to znovu."
                        }

                    } finally {

                        submitting = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {

            if (submitting) {

                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )

            } else {

                Text(
                    if (isSk) {
                        "Odoslať dopyt ZADARMO"
                    } else {
                        "Odeslat poptávku ZDARMA"
                    }
                )
            }
        }
    }
}

@Composable
fun TradespeopleNativeScreen(
    items: List<TradespersonDto>,
    isSk: Boolean
) {

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        items(
            items,
            key = { it.id }
        ) { tp ->

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) {

                Column(
                    modifier = Modifier.padding(16.dp)
                ) {

                    Text(
                        tp.company_name,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )

                    Text(
                        "IČO: ${tp.ico} ${
                            if (tp.ares_verified) "• ARES ✓" else ""
                        } • ${tp.tariff}",
                        fontSize = 12.sp,
                        color = BrandDarkGreen
                    )

                    Spacer(Modifier.height(4.dp))

                    Text(
                        tp.categories.joinToString(" • "),
                        fontSize = 13.sp,
                        color = Color(0xFF475569)
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = if (isSk) {
                            "★ ${tp.avg_rating} (${tp.review_count} recenzií) • Dostupnosť: ${tp.availability}"
                        } else {
                            "★ ${tp.avg_rating} (${tp.review_count} recenzí) • Dostupnost: ${tp.availability}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun AccountAndUpdateNativeScreen(
    me: MeDto?,
    token: String?,
    isSk: Boolean,
    appVersion: AppVersionResponse?,
    api: PortalApi,
    onLoggedIn: (String) -> Unit,
    onLogout: () -> Unit
) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var email by remember {
        mutableStateOf("")
    }

    var password by remember {
        mutableStateOf("")
    }

    var msg by remember {
        mutableStateOf<String?>(null)
    }

    var updateMsg by remember {
        mutableStateOf<String?>(null)
    }

    var loggingIn by remember {
        mutableStateOf(false)
    }

    var updating by remember {
        mutableStateOf(false)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                if (me != null && token != null) {

                    Text(
                        (if (isSk) "Prihlásený: " else "Přihlášen: ") +
                            me.full_name,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )

                    Text(
                        me.email,
                        color = Color.Gray
                    )

                    Button(
                        onClick = onLogout,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFDC2626)
                        )
                    ) {

                        Text(
                            if (isSk) {
                                "Odhlásiť sa"
                            } else {
                                "Odhlásit se"
                            }
                        )
                    }

                } else {

                    Text(
                        if (isSk) {
                            "Prihlásenie remeselníka"
                        } else {
                            "Přihlášení řemeslníka"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )

                    OutlinedTextField(
                        value = email,
                        onValueChange = {
                            email = it
                        },
                        label = {
                            Text("E-mail")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                        },
                        label = {
                            Text(
                                if (isSk) "Heslo" else "Heslo"
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    msg?.let {

                        Text(
                            it,
                            color = Color(0xFFDC2626)
                        )
                    }

                    Button(
                        enabled = !loggingIn,
                        onClick = {

                            if (
                                email.isBlank() ||
                                password.isBlank()
                            ) {

                                msg = if (isSk) {
                                    "Vyplňte e-mail a heslo."
                                } else {
                                    "Vyplňte e-mail a heslo."
                                }

                                return@Button
                            }

                            loggingIn = true
                            msg = null

                            scope.launch {

                                try {

                                    val r = api.login(
                                        LoginRequest(
                                            email.trim(),
                                            password
                                        )
                                    )

                                    if (
                                        r.ok &&
                                        r.token != null
                                    ) {

                                        onLoggedIn(r.token)

                                    } else {

                                        msg = r.error
                                            ?: if (isSk) {
                                                "Chyba prihlásenia"
                                            } else {
                                                "Chyba přihlášení"
                                            }
                                    }

                                } catch (_: Exception) {

                                    msg = if (isSk) {
                                        "Chyba spojenia"
                                    } else {
                                        "Chyba spojení"
                                    }

                                } finally {

                                    loggingIn = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {

                        if (loggingIn) {

                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )

                        } else {

                            Text(
                                if (isSk) {
                                    "Prihlásiť sa"
                                } else {
                                    "Přihlásit se"
                                }
                            )
                        }
                    }
                }
            }
        }

        // Aktualizace aplikace APK z portálu.

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth()
        ) {

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                Text(
                    if (isSk) {
                        "Aktualizácia aplikácie (priamo z nášho webu)"
                    } else {
                        "Aktualizace aplikace (přímo z našeho webu)"
                    },
                    fontWeight = FontWeight.ExtraBold
                )

                Text(
                    "${if (isSk) "Nainštalovaná verzia" else "Nainstalovaná verze"}: " +
                        "${BuildConfig.VERSION_NAME} (kód ${BuildConfig.VERSION_CODE})",
                    fontSize = 13.sp
                )

                val serverVer =
                    appVersion?.version ?: BuildConfig.VERSION_NAME

                val serverCode =
                    appVersion?.apk_version_code ?: BuildConfig.VERSION_CODE

                Text(
                    "${if (isSk) "Posledná verzia na portáli" else "Poslední verze na portálu"}: " +
                        "$serverVer (kód $serverCode)",
                    fontSize = 13.sp,
                    color = BrandDarkGreen
                )

                if (
                    appVersion?.apk_available == true &&
                    appVersion.apk_size_bytes > 0
                ) {

                    val mb = String.format(
                        "%.2f MB",
                        appVersion.apk_size_bytes / 1048576.0
                    )

                    Text(
                        "APK balíček připraven ($mb)",
                        fontSize = 12.sp,
                        color = Color(0xFF475569)
                    )
                }

                updateMsg?.let {

                    Text(
                        it,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Button(
                    enabled = !updating,
                    onClick = {

                        val url = appVersion?.apk_download_url

                        if (
                            appVersion?.apk_available != true ||
                            url.isNullOrBlank()
                        ) {

                            updateMsg = if (isSk) {
                                "Na portáli zatiaľ nie je nahraný nový APK balíček."
                            } else {
                                "Na portálu zatím není nahraný novější APK balíček."
                            }

                        } else {

                            updating = true

                            scope.launch {

                                updateMsg = if (isSk) {
                                    "Sťahujem aktualizáciu APK..."
                                } else {
                                    "Stahuji aktualizaci APK..."
                                }

                                try {

                                    val res =
                                        AppUpdater.downloadAndInstallApk(
                                            context,
                                            url
                                        )

                                    updateMsg = when {

                                        res.isSuccess -> {

                                            if (isSk) {
                                                "Inštalačný balíček pripravený."
                                            } else {
                                                "Instalační balíček připraven."
                                            }
                                        }

                                        res.exceptionOrNull()?.message ==
                                            AppUpdater.ERR_INSTALL_PERMISSION -> {

                                            if (isSk) {
                                                "Povoľte prosím inštaláciu z neznámych zdrojov v otvorenom nastavení a kliknite znova."
                                            } else {
                                                "Povolte prosím instalaci z tohoto zdroje v otevřeném nastavení a klikněte znovu."
                                            }
                                        }

                                        else -> {

                                            if (isSk) {
                                                "Chyba sťahovania aktualizácie."
                                            } else {
                                                "Chyba stahování aktualizace."
                                            }
                                        }
                                    }

                                } catch (_: Exception) {

                                    updateMsg = if (isSk) {
                                        "Nepodarilo sa stiahnuť aktualizáciu."
                                    } else {
                                        "Nepodařilo se stáhnout aktualizaci."
                                    }

                                } finally {

                                    updating = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {

                    if (updating) {

                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )

                    } else {

                        Text(
                            if (isSk) {
                                "Skontrolovať a stiahnuť aktualizáciu APK"
                            } else {
                                "Zkontrolovat a stáhnout aktualizaci APK"
                            }
                        )
                    }
                }
            }
        }
    }
}
