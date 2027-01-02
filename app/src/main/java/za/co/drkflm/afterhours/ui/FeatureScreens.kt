@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package za.co.aftrhrs.ui

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import androidx.core.net.toUri
import androidx.core.content.edit
import android.provider.OpenableColumns
import android.os.Build
import android.view.WindowManager
import android.view.WindowManager.SCREEN_RECORDING_STATE_VISIBLE
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor
import java.util.function.Consumer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.network.httpHeaders
import com.google.android.gms.location.LocationServices
import io.ktor.http.HttpMethod
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import za.co.aftrhrs.AppViewModel
import za.co.aftrhrs.R
import za.co.aftrhrs.data.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import android.text.format.DateUtils
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.VideoView

private fun String?.visibleProfileValue():String? = this?.trim()?.takeIf {
    it.isNotEmpty() && it.lowercase() !in setOf("unavailable","hidden","unknown","not set","n/a","null","off")
}
@Suppress("DEPRECATION")
private fun createVoiceNoteRecorder(context: Context): MediaRecorder =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()

private val chatUrlPattern=Regex("(?:https?://|www\\.)[^\\s<>\\\"']+",RegexOption.IGNORE_CASE)
private fun chatLink(body:String):String?=chatUrlPattern.find(body)?.value?.trimEnd(*"),.!?;:".toCharArray())?.let { raw ->
    val link=if(raw.startsWith("www.",ignoreCase=true)) "https://$raw" else raw
    runCatching { link.toUri() }.getOrNull()?.takeIf { it.scheme?.lowercase() in setOf("http","https") && !it.host.isNullOrBlank() }?.toString()
}

@Composable private fun Header(title:String,subtitle:String?=null,action:(@Composable () -> Unit)?=null){Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(title,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=Color.White);subtitle?.let{Text(it,color=Muted)}};action?.invoke()}}
@Composable private fun authenticatedImageModel(url:String?):ImageRequest { val context=LocalContext.current; return ImageRequest.Builder(context).data(ApiClient.mediaUrl(url)).httpHeaders(ApiClient.imageHeaders()).memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build() }
@Composable private fun ProtectedMediaImage(model:ImageRequest,contentDescription:String?,modifier:Modifier,contentScale:ContentScale){
    Box(modifier.background(Brush.linearGradient(listOf(Electric.copy(alpha=.3f),Panel,HotPink.copy(alpha=.2f)))),contentAlignment=Alignment.Center){
        Icon(Icons.Default.Person,"AFTRHRS profile placeholder",tint=Lavender.copy(alpha=.82f),modifier=Modifier.fillMaxSize(.52f))
        AsyncImage(model,contentDescription,Modifier.matchParentSize(),contentScale=contentScale)
    }
}
@Composable private fun Avatar(url:String?,modifier:Modifier=Modifier){ProtectedMediaImage(authenticatedImageModel(profilePhotoPath(url)),null,modifier.size(62.dp).clip(CircleShape),contentScale=ContentScale.Crop)}
private data class DiscoveryFilters(val online:Boolean=false,val minAge:String="18",val maxAge:String="99",val bodyType:String="",val minHeight:String="",val maxHeight:String="",val minWeight:String="",val maxWeight:String="",val relationshipStatus:String="",val race:String="",val bodyHair:String="",val religion:String="",val tribes:Set<String> = emptySet(),val circumcisionStatus:String="",val position:String="",val kinks:Set<String> = emptySet(),val lookingFor:String="",val interests:String="",val photo:String="all")
private fun canonicalEthnicity(value:String):String=if(value.equals("European",ignoreCase=true))"Caucasian" else value
private suspend fun fetchEthnicityOptions():List<String> = ApiClient.request("profile-options/ethnicity").jsonArray
    .mapNotNull{it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty)}
    .map(::canonicalEthnicity)
    .distinct()
private fun discoveryPath(radius:Int,filters:DiscoveryFilters,advanced:Boolean):String{val values=mutableListOf("radius" to radius.toString());if(advanced){if(filters.online)values+="online" to "true";listOf("minAge" to filters.minAge,"maxAge" to filters.maxAge,"bodyType" to filters.bodyType,"minHeight" to filters.minHeight,"maxHeight" to filters.maxHeight,"minWeight" to filters.minWeight,"maxWeight" to filters.maxWeight,"relationshipStatus" to filters.relationshipStatus,"race" to filters.race,"bodyHair" to filters.bodyHair,"religion" to filters.religion,"circumcisionStatus" to filters.circumcisionStatus,"position" to filters.position,"lookingFor" to filters.lookingFor,"interests" to filters.interests).filter{it.second.isNotBlank()}.forEach{values+=it};if(filters.tribes.isNotEmpty())values+="clanTribe" to filters.tribes.joinToString(",");if(filters.kinks.isNotEmpty())values+="kink" to filters.kinks.joinToString(",");if(filters.photo!="all")values+="photo" to filters.photo};return "discovery?"+values.joinToString("&"){(key,value)->"$key=${URLEncoder.encode(value,StandardCharsets.UTF_8.toString())}"}}

@Composable fun DiscoverScreen(vm:AppViewModel,openPremium:()->Unit = {}) {
    var items by remember { mutableStateOf<JsonArray>(JsonArray(emptyList())) }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<JsonObject?>(null) }
    var filters by remember { mutableStateOf(false) }
    var radius by remember { mutableFloatStateOf(25f) }
    var radiusMax by remember { mutableIntStateOf(25) }
    var ethnicityOptions by remember { mutableStateOf<List<String>>(emptyList()) }
    var advanced by remember { mutableStateOf(false) }
    var pulseScreen by remember { mutableStateOf(false) }
    val serverEntitlements = vm.entitlements.value
    var criteria by remember { mutableStateOf(DiscoveryFilters()) }
    fun load(targetRadius:Float=radius,targetCriteria:DiscoveryFilters=criteria) { vm.runTask { loading=true;try{items=ApiClient.request(discoveryPath(targetRadius.toInt(),targetCriteria,advanced)).jsonObject.array("items")}finally{loading=false} } }
    var savingRadius by remember { mutableStateOf(false) }
    suspend fun syncRadius() {
        if (savingRadius) return
        val config = ApiClient.request("discovery/filters").jsonObject
        runCatching{fetchEthnicityOptions()}.getOrNull()?.let{options->ethnicityOptions=options}
        if(criteria.race.isNotBlank() && ethnicityOptions.isNotEmpty() && criteria.race !in ethnicityOptions) criteria=criteria.copy(race="")
        advanced = serverEntitlements?.bool("advancedFilters") ?: config.bool("advanced")
        radiusMax = if (serverEntitlements?.bool("unlimitedDiscoveryRadius") == true) 20000 else 25
        val stored = config.objectOrNull("preferences")?.get("radiusKm")?.jsonPrimitive?.floatOrNull
        val synced = stored ?: if (advanced) 0f else 25f
        radius = when {
            advanced && synced == 0f -> 0f
            !advanced && synced <= 0f -> radiusMax.toFloat()
            else -> synced.coerceIn(1f, radiusMax.toFloat())
        }
        if (!advanced && stored != null && stored <= 0f) {
            runCatching { ApiClient.request("preferences", HttpMethod.Patch, obj("radiusKm" to radiusMax)) }.discard()
        }
        items = ApiClient.request(discoveryPath(radius.toInt(), criteria, advanced)).jsonObject.array("items")
    }
    LaunchedEffect(vm.user.value?.str("subscription"), vm.entitlements.value) {
        vm.runTask { loading = true; try { syncRadius() } finally { loading = false } }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                delay(30_000)
                runCatching { syncRadius() }.discard()
            }
        }
    }
    val gridRevision = Presence.revision.intValue
    LaunchedEffect(gridRevision) { if(gridRevision>0 && !loading) runCatching { items=ApiClient.request(discoveryPath(radius.toInt(),criteria,advanced)).jsonObject.array("items") }.discard() }
    LaunchedEffect(Unit) { while(true) { delay(30_000); if(!loading) runCatching { items=ApiClient.request(discoveryPath(radius.toInt(),criteria,advanced)).jsonObject.array("items") }.discard() } }
    if(pulseScreen){PulseScreen(vm,openPremium={pulseScreen=false},close={pulseScreen=false},gridProfiles=items);return}
    selected?.let { ProfileScreen(vm,it.str("id")){selected=null}; return }
    Column(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing=loading,onRefresh={load()},modifier=Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=8.dp)) {
                item { Header("The Grid","Nearby members") { Row(verticalAlignment=Alignment.CenterVertically){TextButton({pulseScreen=true}){Icon(Icons.Default.GraphicEq,"Pulse",tint=Lavender);Text(" Pulse",color=Lavender,fontWeight=FontWeight.Bold)};IconButton(openPremium){Icon(Icons.Default.Diamond,"Explore Premium",tint=Lavender)};IconButton({filters=true}){Icon(Icons.Default.Tune,"Filters")} } } }
                items(items.chunked(2)) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal=6.dp)) {
                        row.forEach { profile -> Box(Modifier.weight(1f).padding(6.dp)){ProfileTile(profile.jsonObject){selected=profile.jsonObject}} }
                        if(row.size==1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    if (filters) {
        DiscoveryFilterSheet(radius, criteria, radiusMax, advanced, ethnicityOptions, { filters = false }) { newRadius, newCriteria ->
            val chosen = if (advanced && newRadius == 0f) 0f else newRadius.coerceIn(1f, if (advanced) 20000f else 25f)
            criteria = newCriteria
            filters = false
            vm.runTask {
                savingRadius = true
                try {
                    ApiClient.request("preferences", HttpMethod.Patch, obj("radiusKm" to chosen.toInt()))
                    radius = chosen
                    items = ApiClient.request(discoveryPath(chosen.toInt(), newCriteria, advanced)).jsonObject.array("items")
                } finally {
                    savingRadius = false
                }
            }
        }
    }
}
@Composable private fun DiscoveryNumberField(label:String,value:String,range:IntRange,change:(String)->Unit){OutlinedTextField(value,{raw->val digits=raw.filter(Char::isDigit);change(if(digits.isBlank())"" else digits.toIntOrNull()?.coerceIn(range.first,range.last)?.toString().orEmpty())},label={Text(label)},placeholder={Text("Any")},modifier=Modifier.fillMaxWidth())}
@Composable private fun DiscoveryFilterSheet(initialRadius:Float,initial:DiscoveryFilters,radiusMax:Int,advanced:Boolean,ethnicityOptions:List<String>,dismiss:()->Unit,apply:(Float,DiscoveryFilters)->Unit){var radius by remember{mutableFloatStateOf(initialRadius)};val radiusSliderState=rememberSliderState(value=initialRadius.coerceIn(1f,radiusMax.toFloat()),steps=(radiusMax-2).coerceAtLeast(0),trackRange=1f..radiusMax.toFloat());LaunchedEffect(radius){if(radius>0f)radiusSliderState.value=radius.coerceIn(1f,radiusMax.toFloat())};var f by remember{mutableStateOf(initial)};val races=ethnicityOptions;val bodies=listOf("Toned","Average","Large","Muscular","Slim","Stocky");val relationships=listOf("Committed","Dating","Engaged","Exclusive","Married","Open Relationship","Partnered","Single");val tribes=listOf("Bear","Clean Cut","Daddy","Discreet","Geek","Interracial","Jock","Leather","Otter","Poz","Rugged","Trans","Twink","Sober");val hair=listOf("Smooth","Some","Hairy","Very hairy");val religions=listOf("African traditional spirituality","Christianity","Islam","Hinduism","Judaism","Buddhism","Agnostic","Atheist","Spiritual","Other");val positions=listOf("Top","Top / Vers","Vers","Bottom / Vers","Bottom","Side");val kinks=listOf("Group","Couples","One on One","Oral Only","Threesomes","Public","BDSM","Slave/Master","Toy Fun");ModalBottomSheet(onDismissRequest=dismiss,containerColor=Panel){Column(Modifier.fillMaxWidth().heightIn(max=790.dp).verticalScroll(rememberScrollState()).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){Text("Find your vibe",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=Color.White);EditorSection("Distance"){if(advanced)PrivacyToggle("Unlimited distance",radius==0f){radius=if(it)0f else radiusMax.toFloat()};Text(if(advanced&&radius==0f)"Show members at any distance" else "Within ${radius.toInt()} km",color=Lavender);if(radius!=0f)Slider(state=radiusSliderState,onValueChange={value->radius=value;radiusSliderState.value=value});if(!advanced)Text("Free members are limited to 25 km.",color=Muted,style=MaterialTheme.typography.bodySmall)};EditorSection(if(advanced)"Profile filters" else "Profile filters · Premium"){Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(9.dp)){PrivacyToggle("Online members only",f.online,advanced){f=f.copy(online=it)};DiscoveryNumberField("Minimum age",f.minAge,18..99){f=f.copy(minAge=it)};DiscoveryNumberField("Maximum age",f.maxAge,18..99){f=f.copy(maxAge=it)};SelectField("Body type",f.bodyType,listOf("")+bodies,{if(it.isBlank())"Any body type" else it}){f=f.copy(bodyType=it)};DiscoveryNumberField("Minimum height (cm)",f.minHeight,100..250){f=f.copy(minHeight=it)};DiscoveryNumberField("Maximum height (cm)",f.maxHeight,100..250){f=f.copy(maxHeight=it)};DiscoveryNumberField("Minimum weight (kg)",f.minWeight,30..300){f=f.copy(minWeight=it)};DiscoveryNumberField("Maximum weight (kg)",f.maxWeight,30..300){f=f.copy(maxWeight=it)};SelectField("Relationship",f.relationshipStatus,listOf("")+relationships,{if(it.isBlank())"Any relationship" else it}){f=f.copy(relationshipStatus=it)};SelectField("Ethnicity",f.race,listOf("")+races,{if(it.isBlank())"Any ethnicity" else it}){f=f.copy(race=it)};SelectField("Body hair",f.bodyHair,listOf("")+hair,{if(it.isBlank())"Any body hair" else it}){f=f.copy(bodyHair=it)};SelectField("Religion",f.religion,listOf("")+religions,{if(it.isBlank())"Any religion" else it}){f=f.copy(religion=it)};MultiChoiceField("Tribes · any match",tribes,f.tribes,tribes.size){f=f.copy(tribes=if(it in f.tribes)f.tribes-it else f.tribes+it)};SelectField("Cut / Uncut",f.circumcisionStatus,listOf("","Cut","Uncut"),{if(it.isBlank())"Any" else it}){f=f.copy(circumcisionStatus=it)};SelectField("Position",f.position,listOf("")+positions,{if(it.isBlank())"Any position" else it}){f=f.copy(position=it)};MultiChoiceField("Kinks · any match",kinks,f.kinks,3){f=f.copy(kinks=if(it in f.kinks)f.kinks-it else f.kinks+it)};OutlinedTextField(f.lookingFor,{f=f.copy(lookingFor=it)},label={Text("Looking for · comma separated")},modifier=Modifier.fillMaxWidth());OutlinedTextField(f.interests,{f=f.copy(interests=it)},label={Text("Interests · comma separated")},modifier=Modifier.fillMaxWidth());SelectField("Profile picture",f.photo,listOf("all","with","without"),{when(it){"with"->"With a picture";"without"->"Without a picture";else->"All profiles"}}){f=f.copy(photo=it)}};if(!advanced)Text("Upgrade to Premium to use profile and online filters.",color=Muted,style=MaterialTheme.typography.bodySmall)};Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){OutlinedButton({f=DiscoveryFilters();radius=if(advanced)0f else 25f},Modifier.weight(1f)){Text("Clear all")};ElectricButton({apply(radius,f)},Modifier.weight(1f)){Text("Apply")}};Spacer(Modifier.height(28.dp))}}}
@Composable private fun LazyVerticalGridCompat(items:JsonArray,modifier:Modifier=Modifier,item:@Composable (JsonObject) -> Unit){LazyColumn(modifier=modifier,contentPadding=PaddingValues(horizontal=12.dp,vertical=4.dp)){items(items.chunked(2)){row->Row(Modifier.fillMaxWidth()){row.forEach{Box(Modifier.weight(1f).padding(6.dp)){item(it.jsonObject)}};if(row.size==1)Spacer(Modifier.weight(1f))}}}}
private fun positionGlyph(position:String)=when(position){"Top"->"↑";"Top / Vers"->"↗";"Vers"->"↕";"Bottom / Vers"->"↘";"Bottom"->"↓";"Side"->"↔";else->""}
@Composable private fun GridChip(text:String,symbol:String?=null){Row(Modifier.border(1.dp,HotPink.copy(alpha=.72f),RoundedCornerShape(50)).background(HotPink.copy(alpha=.1f),RoundedCornerShape(50)).padding(horizontal=7.dp,vertical=3.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){symbol?.takeIf{it.isNotBlank()}?.let{Text(it,color=Lavender,style=MaterialTheme.typography.labelSmall)};Text(text,color=Lavender,style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.SemiBold,maxLines=1)}}
@Composable private fun ProfileTile(p:JsonObject,open:()->Unit){
    var liked by remember(p.str("id"),p.bool("liked")){mutableStateOf(p.bool("liked"))}
    var liking by remember(p.str("id")){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val shape=RoundedCornerShape(8.dp)
    val position=p.strOrNull("position").visibleProfileValue()?.takeUnless{it=="Prefer not to say"}
    val status=p.strOrNull("circumcisionStatus")?.takeIf{it=="Cut"||it=="Uncut"}
    val chatted = p.bool("chatted")
    val chattedBorder = Brush.linearGradient(listOf(Electric.copy(alpha=.58f), Lavender.copy(alpha=.46f), Electric.copy(alpha=.5f)))
    val borderBrush = if(chatted) chattedBorder else SolidColor(Color.White.copy(alpha=.12f))
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(Raised).border(if(chatted)2.dp else 1.dp,borderBrush,shape)){
        ProtectedMediaImage(authenticatedImageModel(profilePhotoPath(p.strOrNull("photo"))),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Transparent,.46f to Color.Black.copy(alpha=.12f),1f to Color.Black.copy(alpha=.96f))))
        val presenceState=p.strOrNull("presenceState") ?: if(p.bool("online")) "ONLINE" else "OFFLINE"
        if(presenceState=="ONLINE" || presenceState=="RECENT") Row(Modifier.align(Alignment.TopStart).padding(9.dp).background(Color(0xCC14221B),RoundedCornerShape(12.dp)).padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){Box(Modifier.size(8.dp).background(if(presenceState=="ONLINE")Color(0xFF43D17A)else Color(0xFFFFC66D),CircleShape));Text(if(presenceState=="ONLINE")"Online" else "Recently active",color=Color.White,style=MaterialTheme.typography.labelSmall)}
        Column(Modifier.matchParentSize().padding(9.dp)){
            Spacer(Modifier.weight(1f))
            Text("${p.str("displayName")}${p["age"]?.jsonPrimitive?.contentOrNull?.let{", $it"}.orEmpty()}",fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis,color=Color.White,style=MaterialTheme.typography.titleMedium)
            listOf(p.strOrNull("city").visibleProfileValue(),p.strOrNull("distance").visibleProfileValue()).filterNotNull().takeIf{it.isNotEmpty()}?.let{Text(it.joinToString(" · "),color=Color.White,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)}
            if(position!=null||status!=null)Row(Modifier.padding(top=5.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)){position?.let{GridChip(it,positionGlyph(it))};status?.let{GridChip(it,if(it=="Cut")"✂" else "○")}}
            p.objectOrNull("pulse")?.let { pulse ->
                val intention=PulseIntention.from(pulse.strOrNull("primaryIntent"))
                val expiresAt=pulse.strOrNull("expiresAt")
                if(intention!=null && expiresAt!=null && pulseRemainingSeconds(expiresAt,System.currentTimeMillis(),0L)>0) {
                    Row(Modifier.padding(top=5.dp).clip(RoundedCornerShape(50)).background(Electric.copy(alpha=.72f)).border(1.dp,Cyan,RoundedCornerShape(50)).padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.GraphicEq,"Active Pulse",tint=Color.White,modifier=Modifier.size(13.dp))
                        Text("Pulse · ${intention.title}",color=Color.White,style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Box(Modifier.matchParentSize().clickable(onClick=open))
        if(liked) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(43.dp).clip(CircleShape).background(Color(0xBB333039)).clickable(enabled=!liking){
            liking=true;scope.launch {try {ApiClient.request("likes/${p.str("id")}",HttpMethod.Delete);liked=false}catch(_:Exception){}finally{liking=false}}
        },contentAlignment=Alignment.Center){Text("👍",modifier=Modifier.size(26.dp),fontSize=22.sp)}
    }
}

private fun publicProfileText(value:String?):String? = value.visibleProfileValue()?.takeUnless { it.equals("Prefer not to say",true) || it.equals("Do not show",true) }
@Composable private fun ProfileDetailsSection(title:String, entries:List<Pair<String,String?>>) {
    val visible=entries.mapNotNull { (label,value) -> publicProfileText(value)?.let { label to it } }
    if(visible.isNotEmpty()) Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=Color.White)
        visible.forEach { (label,value) -> Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Text(label,color=Muted,style=MaterialTheme.typography.labelMedium)
            Text(value,color=Color.White)
        } }
    }
}
@Composable private fun LinkedPartnersSection(partners:JsonArray,openProfile:(String)->Unit) {
    val visible=partners.mapNotNull { it as? JsonObject }.filter { it.strOrNull("id")!=null }
    if(visible.isEmpty())return
    Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Linked partners",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=Color.White)
        visible.forEach { partner ->
            Row(Modifier.fillMaxWidth().clickable { openProfile(partner.str("id")) }.padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                val name=partner.str("displayName").ifBlank { "Member" }
                if(!partner.strOrNull("photoUrl").isNullOrBlank()) Avatar(partner.strOrNull("photoUrl"),Modifier.size(52.dp))
                else Box(Modifier.size(52.dp).background(Electric.copy(alpha=.18f),CircleShape),contentAlignment=Alignment.Center){Text(name.first().uppercase(),color=Lavender,fontWeight=FontWeight.Bold)}
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(name,color=Color.White,fontWeight=FontWeight.SemiBold)
                    Text("Confirmed partner",color=Lavender,style=MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Default.ChevronRight,"Open $name profile",tint=Lavender)
            }
        }
    }
}
private fun PulseSession.profileProjection()=buildJsonObject {
    put("primaryIntent",primaryIntent.wire)
    put("secondaryIntents",buildJsonArray{secondaryIntents.forEach{add(it.wire)}})
    if(message==null)put("message",JsonNull)else put("message",message)
    put("expiresAt",expiresAt)
}
@Composable private fun ProfilePulseSection(pulse:JsonObject,serverOffsetMillis:Long=0L) {
    val intention=PulseIntention.from(pulse.strOrNull("primaryIntent")) ?: return
    val expiresAt=pulse.strOrNull("expiresAt") ?: return
    val lifecycleOwner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    var now by remember(expiresAt){mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(lifecycleOwner,expiresAt) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while(true){now=System.currentTimeMillis();delay(60_000)}
        }
    }
    val remaining=pulseRemainingSeconds(expiresAt,now,serverOffsetMillis)
    if(remaining<=0)return
    Column(Modifier.fillMaxWidth().background(Raised,RoundedCornerShape(22.dp)).border(1.dp,Lavender.copy(alpha=.35f),RoundedCornerShape(22.dp)).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically){Text("ACTIVE PULSE",color=Lavender,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelMedium,modifier=Modifier.weight(1f));Text("${(remaining+59)/60} min left",color=Lavender,style=MaterialTheme.typography.labelSmall)}
        Text(intention.title,color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        val secondary=pulse.array("secondaryIntents").mapNotNull { PulseIntention.from((it as? JsonPrimitive)?.contentOrNull)?.title }
        if(secondary.isNotEmpty())Text(secondary.joinToString(" · "),color=Muted)
        pulse.strOrNull("message")?.trim()?.takeIf { it.isNotEmpty() }?.let { Text(it,color=Color.White) }
    }
}
private fun JsonObject.publicList(key:String):String? = array(key).mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let(::publicProfileText) }.takeIf { it.isNotEmpty() }?.joinToString(" · ")
private fun JsonObject.publicString(key:String):String? = publicProfileText(strOrNull(key))
private fun ethnicityDisplay(value:String?):String?=value?.let(::canonicalEthnicity)?.let(::publicProfileText)
private data class ProfileSocialDestination(val key:String,val title:String,val uri:Uri)
private fun profileSocialDestination(key:String,title:String,raw:String?):ProfileSocialDestination? {
    val value=raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if(value.startsWith("//"))return null
    val scheme=runCatching { java.net.URI(value).scheme?.lowercase() }.getOrNull()
    val normalized=when {
        scheme!=null -> if(scheme=="http"||scheme=="https")value else return null
        value.contains('.')||value.contains('/') -> "https://$value"
        else -> {
            if(key=="website"||!value.trim('@').matches(Regex("[a-zA-Z0-9._-]{1,60}")))return null
            val handle=Uri.encode(value.trim('@'))
            when(key){
                "instagram"->"https://www.instagram.com/$handle"
                "facebook"->"https://www.facebook.com/$handle"
                "tiktok"->"https://www.tiktok.com/@$handle"
                "x"->"https://x.com/$handle"
                "snapchat"->"https://www.snapchat.com/add/$handle"
                else->return null
            }
        }
    }
    val parsed=runCatching { java.net.URI(normalized) }.getOrNull() ?: return null
    val host=parsed.host?.lowercase()?.takeIf { it.contains('.') } ?: return null
    if(parsed.scheme?.lowercase() !in setOf("http","https")||parsed.userInfo!=null)return null
    val allowed=when(key){
        "instagram"->listOf("instagram.com")
        "facebook"->listOf("facebook.com","fb.com")
        "tiktok"->listOf("tiktok.com")
        "x"->listOf("x.com","twitter.com")
        "snapchat"->listOf("snapchat.com")
        "website"->emptyList()
        else->return null
    }
    if(allowed.isNotEmpty()&&allowed.none { host==it||host.endsWith(".$it") })return null
    return ProfileSocialDestination(key,title,parsed.toASCIIString().toUri())
}
@Composable private fun ProfileSocialLinksSection(links:JsonObject,onOpen:(ProfileSocialDestination)->Unit) {
    val definitions=listOf("instagram" to "Instagram","facebook" to "Facebook","tiktok" to "TikTok","x" to "X","snapchat" to "Snapchat","website" to "Website")
    val destinations=definitions.mapNotNull { (key,title)->profileSocialDestination(key,title,links.strOrNull(key)) }
    if(destinations.isEmpty())return
    Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text("Social links",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=Color.White)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
            destinations.forEach { destination ->
                val mark=when(destination.key) { "instagram"->R.drawable.social_instagram; "facebook"->R.drawable.social_facebook; "tiktok"->R.drawable.social_tiktok; "x"->R.drawable.social_x; "snapchat"->R.drawable.social_snapchat; else->null }
                val brand=when(destination.key) { "instagram"->Color(0xFFE1306C); "facebook"->Color(0xFF1877F2); "tiktok"->Color(0xFF25F4EE); "x"->Color.White; "snapchat"->Color(0xFFFFE500); else->Lavender }
                Surface(onClick={onOpen(destination)},shape=CircleShape,color=Color.White.copy(alpha=.08f),modifier=Modifier.size(48.dp)) {
                    Box(contentAlignment=Alignment.Center) {
                        if(mark!=null) Icon(painterResource(mark),destination.title,tint=brand,modifier=Modifier.size(24.dp)) else Icon(Icons.AutoMirrored.Filled.OpenInNew,destination.title,tint=brand,modifier=Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable fun ProfileScreen(vm:AppViewModel,id:String,reportConversationId:String?=null,reportGroupId:String?=null,back:()->Unit){
    var linkedPartnerId by remember(id){mutableStateOf<String?>(null)}
    BackHandler(enabled=linkedPartnerId==null,onBack=back)
    linkedPartnerId?.let { partnerId -> ProfileScreen(vm,partnerId){linkedPartnerId=null};return }
    var p by remember{mutableStateOf<JsonObject?>(null)}
    var ownPulse by remember(id){mutableStateOf<JsonObject?>(null)}
    var ownPulseServerOffset by remember(id){mutableLongStateOf(0L)}
    val isOwnProfile=vm.user.value?.str("id")==id
    var safety by remember{mutableStateOf(false)}
    var reportWithBlock by remember(id){mutableStateOf<Boolean?>(null)}
    var reportContentType by remember(id){mutableStateOf("PROFILE")}
    var reportContentId by remember(id){mutableStateOf<String?>(null)}
    var liked by remember(id){mutableStateOf(false)}
    var liking by remember(id){mutableStateOf(false)}
    var crushed by remember(id){mutableStateOf(false)}
    var crushing by remember(id){mutableStateOf(false)}
    var openingMessage by remember(id){mutableStateOf(false)}
    var fullScreenPhoto by remember(id){mutableIntStateOf(-1)}
    if(fullScreenPhoto>=0){
        BackHandler{fullScreenPhoto=-1}
        androidx.compose.ui.window.Dialog(onDismissRequest={fullScreenPhoto=-1},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
            val selectedPhoto=p?.array("photos")?.mapNotNull{it as? JsonObject}?.filter{profilePhotoPath(it.strOrNull("url"))!=null}?.getOrNull(fullScreenPhoto)
            Box(Modifier.fillMaxSize().background(Color.Black).clickable{fullScreenPhoto=-1},contentAlignment=Alignment.Center){
                ProtectedMediaImage(authenticatedImageModel(profilePhotoPath(selectedPhoto?.strOrNull("url"))),"Profile photo",Modifier.fillMaxSize().padding(12.dp),contentScale=ContentScale.Fit)
                IconButton({fullScreenPhoto=-1},Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color.Black.copy(alpha=.55f),CircleShape)){Icon(Icons.Default.Close,"Close full screen photo",tint=Color.White)}
                if(!isOwnProfile&&selectedPhoto!=null)Button(onClick={reportContentType="PROFILE_PHOTO";reportContentId=selectedPhoto.strOrNull("id");fullScreenPhoto=-1;reportWithBlock=false},modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=30.dp)){Icon(Icons.Default.Report,null);Text(" Report this image")}
            }
        }
    }
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    LaunchedEffect(id,isOwnProfile){vm.runTask{val data=ApiClient.request("profiles/$id").jsonObject;p=data;liked=data.bool("liked");crushed=data.bool("crushed");if(isOwnProfile){val me=runCatching{ApiClient.pulseRequest("me").asPulseMe()}.getOrNull();ownPulse=me?.session?.profileProjection();ownPulseServerOffset=me?.serverTime?.let{runCatching{Instant.parse(it).toEpochMilli()-System.currentTimeMillis()}.getOrNull()}?:0L}else{ownPulse=null;ownPulseServerOffset=0L}}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){
        Header(p?.objectOrNull("profile")?.str("displayName")?:"Profile"){IconButton(back){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back",tint=Color.White)}}
        p?.let{data->
            val profile=data.objectOrNull("profile")?:return@let
            val photos=JsonArray(data.array("photos").filter{profilePhotoPath((it as? JsonObject)?.strOrNull("url"))!=null})
            if(photos.isNotEmpty()){
                val pagerState=androidx.compose.foundation.pager.rememberPagerState(pageCount={photos.size})
                Box(Modifier.fillMaxWidth().height(430.dp)){
                    androidx.compose.foundation.pager.HorizontalPager(state=pagerState,modifier=Modifier.fillMaxSize()) { page ->
                        ProtectedMediaImage(authenticatedImageModel(profilePhotoPath(photos[page].jsonObject.str("url"))),"Profile photo",Modifier.fillMaxSize().clickable{fullScreenPhoto=page},contentScale=ContentScale.Crop)
                    }
                    if(photos.size>1){
                        Row(Modifier.align(Alignment.BottomCenter).padding(bottom=12.dp).background(Color.Black.copy(alpha=.6f),RoundedCornerShape(20.dp)).padding(horizontal=12.dp,vertical=7.dp),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically){
                            photos.indices.forEach { index ->
                                Box(Modifier.size(if(index==pagerState.currentPage)8.dp else 6.dp).background(if(index==pagerState.currentPage)Color.White else Color.White.copy(alpha=.4f),CircleShape))
                            }
                            Text("${pagerState.currentPage+1}/${photos.size}",color=Color.White,style=MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            } else ProtectedMediaImage(authenticatedImageModel(null),"No profile photo",Modifier.fillMaxWidth().height(430.dp),contentScale=ContentScale.Crop)
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Text("${profile.str("displayName")}${data["age"]?.jsonPrimitive?.contentOrNull?.let{", $it"}.orEmpty()}",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=Color.White,modifier=Modifier.weight(1f),maxLines=2,overflow=TextOverflow.Ellipsis)
                    if(data.bool("verified"))Icon(Icons.Default.Verified,"Verified profile",tint=Color(0xFF78E8FF),modifier=Modifier.size(24.dp))
                }
                val location=data.objectOrNull("location")
                val metadata=listOf(location?.strOrNull("city").visibleProfileValue(),location?.strOrNull("distance").visibleProfileValue(),profile.strOrNull("presenceLabel").visibleProfileValue()).filterNotNull()
                if(metadata.isNotEmpty())Text(metadata.joinToString(" · "),color=Lavender)
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    ElectricButton({if(!liking&&!openingMessage){liking=true;scope.launch{try{val wasLiked=liked;ApiClient.request("likes/$id",if(wasLiked)HttpMethod.Delete else HttpMethod.Post);liked=!wasLiked}catch(e:Exception){vm.error.value=e.message?:"Could not update this like"}finally{liking=false}}}},Modifier.weight(1f)){Text("👍");Text(if(liking)" Updating..." else if(liked)" Unlike" else " Like")}
                    ElectricButton({if(!crushing&&!openingMessage&&!isOwnProfile){crushing=true;scope.launch{try{val wasCrushed=crushed;ApiClient.request("crushes/$id",if(wasCrushed)HttpMethod.Delete else HttpMethod.Post);crushed=!wasCrushed}catch(e:Exception){vm.error.value=e.message?:"Could not update this crush"}finally{crushing=false}}}},Modifier.weight(1f),enabled=!crushing&&!openingMessage&&!isOwnProfile){Text("❤️");Text(if(crushing)" Updating..." else if(crushed)" Uncrush" else " Crush")}
                    ElectricButton({if(!liking&&!openingMessage){openingMessage=true;scope.launch{try{val conversation=ApiClient.request("conversations",HttpMethod.Post,obj("userId" to id)).jsonObject;val conversationId=conversation.str("id");if(conversationId.isBlank())throw IllegalStateException("Could not open conversation");vm.pendingConversation.value=conversationId}catch(e:Exception){vm.error.value=e.message?:"Could not open chat"}finally{openingMessage=false}}}},Modifier.weight(1f)){Icon(Icons.AutoMirrored.Filled.Chat,null);Text(" Chat")}
                }
                (data.objectOrNull("pulse") ?: if(isOwnProfile)ownPulse else null)?.let { pulse -> ProfilePulseSection(pulse,ownPulseServerOffset) }
                LinkedPartnersSection(data.array("partners")){partnerId->linkedPartnerId=partnerId}
                if(data.bool("hasPrivateGalleries")) Row(Modifier.fillMaxWidth().glassCard(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){Icon(Icons.Default.Lock,"Private Vaults",tint=Lavender);Column{Text("Private Vaults",fontWeight=FontWeight.Bold,color=Color.White);Text("A little mystery awaits. Vaults are shared by invitation.",color=Muted,style=MaterialTheme.typography.bodySmall)}}
                BucketListProfileSection(id, isOwnProfile)
                profile.publicString("bio")?.let { Text(it,Modifier.glassCard(),color=Color.White) }
                ProfileDetailsSection("About",listOf(
                    "Gender" to profile.publicString("gender"),
                    "Identity" to profile.publicString("identity"),
                    "Pronouns" to profile.publicString("pronouns"),
                    "Position" to profile.publicString("position"),
                    "Cut / Uncut" to profile.publicString("circumcisionStatus"),
                    "Body type" to profile.publicString("bodyType"),
                    "Relationship" to profile.publicString("relationshipStatus"),
                    "Catch me at" to profile.publicString("catchMeAt"),
                    "Explicit pictures" to profile.publicString("acceptExplicitPics"),
                    "Ethnicity" to ethnicityDisplay(profile.strOrNull("race")),
                    "Body hair" to profile.publicString("bodyHair"),
                    "Religion" to profile.publicString("religion"),
                    "Tribes" to profile.publicString("clanTribe"),
                    "Height" to profile["heightCm"]?.jsonPrimitive?.intOrNull?.let { "$it cm" },
                    "Weight" to profile["weightKg"]?.jsonPrimitive?.intOrNull?.let { "$it kg" }
                ))
                ProfileDetailsSection("Looking for",listOf(
                    "Intentions" to profile.publicList("intentions"),
                    "Interests" to profile.publicList("interests"),
                    "Kinks" to profile.publicList("kinks"),
                    "Tags" to profile.publicList("tags")
                ))
                ProfileDetailsSection("Health",listOf(
                    "HIV status" to profile.publicString("hivStatus"),
                    "Last HIV test" to (if(profile.publicString("hivStatus")!=null) profile.publicString("hivLastTestDate")?.take(10) else null),
                    "PrEP" to profile.publicString("prepStatus")
                ))
                profile.objectOrNull("socialLinks")?.let { links -> ProfileSocialLinksSection(links){destination->runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,destination.uri))}.onFailure{vm.error.value="Unable to open this social link."}} }
        TextButton({reportContentType="PROFILE";reportContentId=null;safety=true},Modifier.align(Alignment.CenterHorizontally)){Text("Block or report",color=Color(0xFFFFB4AB))}
            }
        }
    }
    if(safety)AlertDialog(
        onDismissRequest={safety=false},
        title={Text("Safety actions")},
        text={Text("Choose whether to block this member, submit a report, or do both.")},
        confirmButton={Column{
            TextButton(onClick={safety=false;vm.runTask{ApiClient.request("blocks",HttpMethod.Post,obj("userId" to id));vm.error.value="Member blocked."}}){Text("Block")}
            TextButton(onClick={safety=false;reportWithBlock=false}){Text("Report")}
            TextButton(onClick={safety=false;reportWithBlock=true}){Text("Block & report")}
        }},
        dismissButton={TextButton(onClick={safety=false}){Text("Cancel")}}
    )
    reportWithBlock?.let { blockAfterReport ->
        MemberReportDialog(
            vm = vm,
            memberId = id,
            memberName = p?.objectOrNull("profile")?.strOrNull("displayName") ?: "member",
            conversationId = reportConversationId,
            groupId = reportGroupId,
            blockAfterReport = blockAfterReport,
            contentType = reportContentType,
            contentId = reportContentId,
            onDismiss = { reportWithBlock = null },
        )
    }
}

@Composable fun LikesScreen(vm:AppViewModel) {
    var crushCount by remember { mutableStateOf<Int?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<JsonArray>(JsonArray(emptyList())) }
    var selected by remember { mutableStateOf<String?>(null) }
    suspend fun load() {
        val data=ApiClient.request(when(tab){0->"likes/received";1->"likes";2->"likes/matches";else->"crushes"})
        items=if(data is JsonArray)data else data.jsonObject.array("items")
        runCatching { crushCount=ApiClient.request("crushes/count").jsonObject.int("count") }.discard()
    }
    LaunchedEffect(tab,selected) { if(selected==null) vm.runTask { load() } }
    selected?.let { ProfileScreen(vm,it){selected=null};return }
    Column {
        Header("Likes","Connections waiting in the wings")
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp).glassCard(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Text("❤️",fontSize=18.sp)
            Column(Modifier.weight(1f)) {
                Text("Crushes on you",fontWeight=FontWeight.Bold,color=Color.White)
                Text("Only the count is visible. Crushes stay private.",color=Muted,style=MaterialTheme.typography.labelSmall)
            }
            Text(crushCount?.toString()?:"—",fontWeight=FontWeight.Bold,color=Lavender,style=MaterialTheme.typography.titleLarge)
        }
        PrimaryScrollableTabRow(tab,edgePadding=12.dp){Tab(tab==0,{tab=0},text={Text("Liked you",maxLines=1)});Tab(tab==1,{tab=1},text={Text("You liked",maxLines=1)});Tab(tab==2,{tab=2},text={Text("Matches",maxLines=1)});Tab(tab==3,{tab=3},text={Text("My Crushes",maxLines=1)})}
        LazyColumn {
            if(items.isEmpty()) item { Text(if(tab==3)"You haven’t crushed on anyone yet." else "No likes here yet.",color=Muted,modifier=Modifier.padding(24.dp)) }
            items(items.size) { i ->
                val p=items[i].jsonObject
                val detail=listOf(p.strOrNull("city").visibleProfileValue(),p.strOrNull("bio").visibleProfileValue()).filterNotNull().joinToString(" · ").takeIf{it.isNotBlank()}
                ListItem(content={Text(p.str("displayName"),fontWeight=FontWeight.Bold)},supportingContent=detail?.let{{Text(it,maxLines=2)}},leadingContent={Avatar(p.strOrNull("photo"),Modifier.size(52.dp))},modifier=Modifier.clickable{selected=p.str("id")})
            }
        }
    }
}

private fun conversationPreview(c:JsonObject):String { val m=c.objectOrNull("lastMessage"); if(c.str("status")=="REQUESTED")return when { m==null->"Message request";m.bool("viewOnce")->"Quickie 😈 in message request";m.str("body").startsWith("GALLERY_SHARE:")->"Vault shared in message request";m.str("body").startsWith("LOCATION:")->"Location shared in message request";m.str("kind").uppercase() in setOf("IMAGE","GIF")->"Photo in message request";m.str("kind").uppercase()=="VIDEO"->"Video in message request";m.str("kind").uppercase()=="VOICE"->"Voice note in message request";else->"Message request: ${m.str("body").take(72)}" };if(m==null)return "Start chatting";val body=m.str("body");if(body.startsWith("GALLERY_SHARE:"))return "Vault shared";if(body.startsWith("LOCATION:"))return "📍 Shared location";return when(m.str("kind").uppercase()){ "IMAGE","GIF"->"Image received";"VIDEO"->"Video received";"VOICE"->"Voice note received";"GALLERY"->"Vault shared";else->body } }
@Composable fun InboxScreen(vm:AppViewModel, chatsReselect:Int=0){
    var tab by remember{mutableIntStateOf(0)}
    var items by remember{mutableStateOf<JsonArray>(JsonArray(emptyList()))}
    var chat by remember{mutableStateOf<JsonObject?>(null)}
    LaunchedEffect(chatsReselect){if(chatsReselect>0)chat=null}
    var newGroup by remember{mutableStateOf(false)}
    var deleteTarget by remember{mutableStateOf<JsonObject?>(null)}
    var deleting by remember{mutableStateOf(false)}
    var deleteScope by remember{mutableStateOf("me")}
    var canDeleteForEveryone by remember { mutableStateOf(false) }
    suspend fun refreshEntitlements(){
        canDeleteForEveryone=vm.entitlements.value?.bool("deleteConversationForEveryone")==true
        if(!canDeleteForEveryone && deleteScope=="everyone")deleteScope="me"
    }
    suspend fun load(){val result=ApiClient.request(if(tab==0)"conversations" else "group-chats").jsonArray;items=if(tab==0)JsonArray(result.filter{(it as? JsonObject)?.let(::visibleDirectConversation)==true}) else result;vm.refreshUnread();runCatching{refreshEntitlements()}.discard()}
    LaunchedEffect(tab){vm.runTask{load()}}
    val inboxRevision = Presence.revision.intValue
    LaunchedEffect(tab,inboxRevision) { if(inboxRevision>0) runCatching { load() }.discard() }
    LaunchedEffect(tab) { while(true) { delay(30_000); runCatching { load() }.discard() } }
    LaunchedEffect(vm.pendingConversation.value){vm.pendingConversation.value?.let{id->tab=0;try{val all=ApiClient.request("conversations").jsonArray;chat=all.firstOrNull{it.jsonObject.str("id")==id}?.jsonObject;if(chat==null)vm.error.value="Conversation could not be found. Please try again."}catch(e:Exception){vm.error.value=e.message?:"Could not load conversation"}finally{vm.pendingConversation.value=null}}}
    LaunchedEffect(vm.pendingGroup.value){vm.pendingGroup.value?.let{id->tab=1;vm.runTask{items=ApiClient.request("group-chats").jsonArray;chat=items.firstOrNull{it.jsonObject.str("id")==id}?.jsonObject;vm.pendingGroup.value=null}}}
    chat?.let{if(tab==0)DirectChat(vm,it){chat=null;vm.runTask{load()}}else GroupChatScreen(vm,it){chat=null;vm.runTask{load()}};return}
    Column{
        Header("Chats","Messages, requests and groups"){
            if(tab==1)IconButton({newGroup=true},Modifier.background(Electric.copy(alpha=.22f),CircleShape)){Icon(Icons.Default.GroupAdd,"Create group",tint=Electric)}
        }
        PrimaryTabRow(tab){Tab(tab==0,{tab=0},text={Text("Direct")});Tab(tab==1,{tab=1},text={Text("Groups")})}
        LazyColumn(Modifier.fillMaxSize()){
            if(items.isEmpty())item{Box(Modifier.fillParentMaxSize().padding(36.dp),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){Icon(if(tab==0)Icons.Default.ChatBubbleOutline else Icons.Default.Groups,null,tint=Muted,modifier=Modifier.size(72.dp));Text(if(tab==0)"No messages yet" else "No group chats",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=Color.White);Text(if(tab==0)"Start a conversation from a member profile." else "Create a group with two or more mutual matches.",color=Muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center);if(tab==1)ElectricButton({newGroup=true}){Icon(Icons.Default.GroupAdd,null);Text(" Create group")}}}}
            items(items.size){i->val c=items[i].jsonObject;val other=c.objectOrNull("other");val streak=c.objectOrNull("chatStreak");val streakStatus=streak?.strOrNull("status");ListItem(content={Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){Text(if(tab==0)other?.str("displayName").orEmpty()else c.str("title"),fontWeight=FontWeight.Bold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis);if(tab==0&&c.str("status")!="REQUESTED"&&streakStatus=="active")Text("🔥 ${streak.int("days")}",modifier=Modifier.background(Color(0x33FF8A4D),RoundedCornerShape(50)).border(1.dp,Color(0x66FF8A4D),RoundedCornerShape(50)).padding(horizontal=7.dp,vertical=3.dp),color=Color(0xFFFFD0A1),style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold)}},supportingContent={if(tab==0)Column{Text(conversationPreview(c),maxLines=1,color=Muted);Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){Box(Modifier.size(7.dp).background(if(other?.bool("online")==true)Color(0xFF43D17A)else Color.Gray,CircleShape));Text(if(other?.bool("online")==true)"Online" else "Offline",color=Muted,style=MaterialTheme.typography.labelSmall)}}else Text(c.array("members").joinToString(", "){it.jsonObject.str("name")}.ifBlank{"${c.int("pendingCount")} pending"},maxLines=1,color=Muted)},leadingContent={if(tab==0)Avatar(other?.strOrNull("photo"),Modifier.size(52.dp))else if(!c.strOrNull("photoUrl").isNullOrBlank())Avatar(c.strOrNull("photoUrl"),Modifier.size(52.dp))else Box(Modifier.size(52.dp).background(Electric.copy(alpha=.18f),CircleShape),contentAlignment=Alignment.Center){Icon(Icons.Default.Groups,null,tint=Lavender)}},trailingContent={if(c.int("unreadCount")>0)Badge{Text(c.int("unreadCount").toString())}},colors=ListItemDefaults.colors(containerColor=Color.Transparent),modifier=Modifier.combinedClickable(onClick={chat=c},onLongClick={deleteScope="me";deleteTarget=c}));if(i<items.lastIndex)HorizontalDivider(modifier=Modifier.fillMaxWidth().padding(horizontal=18.dp),thickness=0.7.dp,color=Electric.copy(alpha=0.24f))}
        }
    }
    deleteTarget?.let{target->
        val isGroup=tab==1
        AlertDialog(
            onDismissRequest={if(!deleting)deleteTarget=null},
            title={Text(if(isGroup)"Leave group chat?" else "Delete conversation?")},
            text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
                if(isGroup)Text("This will leave the group and remove it from your chats. Other participants can continue chatting.")
                else {
                    Text("Choose who this conversation is deleted for:")
                    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth().clickable{deleteScope="me"}){
                        RadioButton(selected=deleteScope=="me",onClick={deleteScope="me"})
                        Text("Delete for me")
                    }
                    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth().clickable{if(canDeleteForEveryone)deleteScope="everyone"}){
                        RadioButton(selected=deleteScope=="everyone",onClick={deleteScope="everyone"},enabled=canDeleteForEveryone)
                        Column{
                            Text("Delete for both parties")
                            if(!canDeleteForEveryone)Text("Premium only",color=Lavender,style=MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(if(deleteScope=="everyone")"Permanently deletes the conversation for both people. This cannot be undone." else "Removes the conversation from your chat list. The other person keeps their copy.",color=Muted,style=MaterialTheme.typography.bodySmall)
                }
            }},
            confirmButton={TextButton(onClick={
                if(!deleting)vm.runTask{
                    deleting=true
                    try{
                        if(isGroup)ApiClient.request("group-chats/${target.str("id")}/leave",HttpMethod.Post)
                        else ApiClient.request("conversations/${target.str("id")}?scope=$deleteScope",HttpMethod.Delete)
                        deleteTarget=null
                        load()
                    }finally{deleting=false}
                }
            },enabled=!deleting){Text(if(isGroup)"Leave group" else if(deleteScope=="everyone")"Delete for both" else "Delete for me",color=Color(0xFFFF777E))}},
            dismissButton={TextButton({deleteTarget=null},enabled=!deleting){Text("Cancel")}}
        )
    }
    if(newGroup)NewGroupSheet(vm,{newGroup=false}){created->newGroup=false;vm.runTask{load();chat=items.firstOrNull{it.jsonObject.str("id")==created}?.jsonObject}}
}

@Composable private fun NewGroupSheet(vm:AppViewModel,dismiss:()->Unit,created:(String)->Unit){
    var title by remember{mutableStateOf("")}
    var eligible by remember{mutableStateOf<JsonArray?>(null)}
    var selected by remember{mutableStateOf(setOf<String>())}
    var busy by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){vm.runTask{eligible=ApiClient.request("group-chats/eligible").jsonArray}}
    ModalBottomSheet(onDismissRequest=dismiss,containerColor=Panel){Column(Modifier.fillMaxWidth().heightIn(max=760.dp).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        Text("New group",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=Color.White)
        OutlinedTextField(title,{title=it.take(60)},label={Text("Group name")},placeholder={Text("Friday night crew")},singleLine=true,modifier=Modifier.fillMaxWidth())
        Text("Invite mutual matches · ${selected.size}/10",color=Lavender,fontWeight=FontWeight.Bold)
        val people=eligible
        when{people==null->Box(Modifier.fillMaxWidth().height(220.dp),contentAlignment=Alignment.Center){CircularProgressIndicator()};people.isEmpty()->Box(Modifier.fillMaxWidth().height(220.dp),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Default.PersonOff,null,tint=Muted,modifier=Modifier.size(52.dp));Text("No eligible members",fontWeight=FontWeight.Bold);Text("Participants must be verified mutual matches who allow requests.",color=Muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}};else->LazyColumn(Modifier.heightIn(max=390.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){items(people.size){index->val person=people[index].jsonObject;val id=person.str("id");val checked=id in selected;ListItem(content={Text(person.str("name"),fontWeight=FontWeight.SemiBold,color=Color.White)},leadingContent={Avatar(person.strOrNull("photo"),Modifier.size(46.dp))},trailingContent={Icon(if(checked)Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,null,tint=Lavender)},colors=ListItemDefaults.colors(containerColor=Color.Transparent),modifier=Modifier.clickable{selected=if(checked)selected-id else if(selected.size<10)selected+id else selected})}}}
        ElectricButton(onClick={busy=true;vm.runTask{try{val result=ApiClient.request("group-chats",HttpMethod.Post,obj("title" to title.trim(),"participantIds" to selected.toList())).jsonObject;created(result.str("id"))}finally{busy=false}}},enabled=title.trim().length>=2&&selected.size>=2&&!busy){if(busy)CircularProgressIndicator(Modifier.size(20.dp),color=Color.White,strokeWidth=2.dp)else{Icon(Icons.Default.Groups,null);Text(" Create group")}}
        OutlinedButton(dismiss,Modifier.fillMaxWidth()){Text("Cancel")};Spacer(Modifier.height(22.dp))
    }}
}

@Composable private fun DirectChat(vm:AppViewModel,c:JsonObject,back:()->Unit){
    BackHandler(onBack=back)
    val context=LocalContext.current
    val id=c.str("id")
    val creatorAnnouncement=c.bool("systemAnnouncement")
    var other by remember(c.str("id")) { mutableStateOf(c.objectOrNull("other")) }
    var voiceNoteComposer by remember(id){mutableStateOf(false)}
    var pulseExpiresAt by remember(id){mutableStateOf<String?>(null)}
    var pulseClock by remember(id){mutableLongStateOf(System.currentTimeMillis())}
    var requestStatus by remember(id){mutableStateOf(c.str("status"))}
    var requesterId by remember(id){mutableStateOf(c.str("requestedById"))}
    var chatStreak by remember(id){mutableStateOf(c.objectOrNull("chatStreak"))}
    var responding by remember(id){mutableStateOf(false)}
    val isIncomingRequest=requestStatus=="REQUESTED" && requesterId!=vm.user.value?.str("id")
    LaunchedEffect(id,requestStatus,other?.strOrNull("userId"),other?.strOrNull("id")) {
        pulseExpiresAt=null
        val memberId=other?.strOrNull("userId")?:other?.strOrNull("id")
        if(requestStatus!="REQUESTED"&&!memberId.isNullOrBlank()){
            pulseExpiresAt=runCatching{ApiClient.request("profiles/$memberId").jsonObject.objectOrNull("pulse")?.strOrNull("expiresAt")}.getOrNull()
        }
    }
    LaunchedEffect(pulseExpiresAt){
        while(pulseExpiresAt!=null){
            pulseClock=System.currentTimeMillis()
            if(pulseRemainingSeconds(pulseExpiresAt!!,pulseClock,0L)<=0){pulseExpiresAt=null;break}
            delay(5_000)
        }
    }
    var safety by remember(id){mutableStateOf(false)}
    var blockAfterReport by remember(id){mutableStateOf(false)}
    suspend fun refreshRequest(){
        val current=ApiClient.request("conversations").jsonArray.firstOrNull{it.jsonObject.str("id")==id}?.jsonObject
        if(current!=null){requestStatus=current.str("status");requesterId=current.str("requestedById");chatStreak=current.objectOrNull("chatStreak")}
    }

    val chatRevision = Presence.revision.intValue
    LaunchedEffect(id,chatRevision) { if(chatRevision>0) runCatching { other=ApiClient.request("conversations").jsonArray.firstOrNull { it.jsonObject.str("id")==id }?.jsonObject?.objectOrNull("other") ?: other }.discard() }
    LaunchedEffect(id) { while(true) { delay(30_000); runCatching { other=ApiClient.request("conversations").jsonArray.firstOrNull { it.jsonObject.str("id")==id }?.jsonObject?.objectOrNull("other") ?: other }.discard() } }
    LaunchedEffect(id, Presence.revision.intValue) { runCatching { val current=ApiClient.request("conversations").jsonArray.firstOrNull{it.jsonObject.str("id")==id}?.jsonObject;if(current!=null)chatStreak=current.objectOrNull("chatStreak") }.discard() }
    val typingEventRevision=Presence.typingRevision.intValue
    var remoteTyping by remember(id){mutableStateOf(false)}
    var typingDots by remember(id){mutableIntStateOf(1)}
    var text by remember{mutableStateOf("")}
    LaunchedEffect(id,typingEventRevision){
        remoteTyping=Presence.typingConversation.value==id
        if(remoteTyping){
            delay(3_500)
            remoteTyping=false
        }
    }
    LaunchedEffect(id,remoteTyping){
        while(remoteTyping){delay(420);typingDots=typingDots%3+1}
    }
    LaunchedEffect(id,text){
        if(text.isNotBlank() && !isIncomingRequest && !creatorAnnouncement){
            Presence.sendTyping(id,true)
            delay(1_600)
            Presence.sendTyping(id,false)
        }else Presence.sendTyping(id,false)
    }
    DisposableEffect(id){onDispose{Presence.sendTyping(id,false)}}
    var messages by remember{mutableStateOf<JsonArray>(JsonArray(emptyList()))}
    var viewedProfile by remember{mutableStateOf<String?>(null)}
    var reportOpen by remember(id){mutableStateOf(false)}
    var reportContentType by remember(id){mutableStateOf("CHAT")}
    var reportContentId by remember(id){mutableStateOf<String?>(null)}
    var openedQuickieMessage by remember(id){mutableStateOf<JsonObject?>(null)}
    var replyingTo by remember { mutableStateOf<JsonObject?>(null) }
    var attach by remember{mutableStateOf(false)}
    var pendingChatPhotos by remember(id){mutableStateOf<List<Uri>>(emptyList())}
    var sendingChatPhotos by remember(id){mutableStateOf(false)}
    var cameraFile by remember{mutableStateOf<File?>(null)}
    var cameraVideoFile by remember{mutableStateOf<File?>(null)}
    var cameraChoice by remember{mutableStateOf(false)}
    var mediaChoice by remember{mutableStateOf(false)}
    var myMediaOpen by remember{mutableStateOf(false)}
    var myMediaQuickie by remember{mutableStateOf(false)}
    var chooseGallery by remember{mutableStateOf(false)}
    var openedGallery by remember{mutableStateOf<JsonObject?>(null)}
    var openedGalleryOwnerId by remember{mutableStateOf<String?>(null)}
    var quickiePicker by remember { mutableStateOf(false) }
    var openedQuickie by remember { mutableStateOf<Pair<ByteArray,String>?>(null) }
    val listState=rememberLazyListState()
    suspend fun load(){
        if(requestStatus=="REQUESTED" && requesterId!=vm.user.value?.str("id")){messages=c.objectOrNull("lastMessage")?.let{JsonArray(listOf(it))}?:JsonArray(emptyList());return}
        messages=ApiClient.request("conversations/$id/messages").jsonArray
        val unread=messages.map{it.jsonObject}.filter{it.str("senderId")!=vm.user.value?.str("id")}.map{it.str("id")}.filter{it.isNotBlank()}
        if(unread.isNotEmpty())runCatching{ApiClient.request("conversations/$id/read",HttpMethod.Post,buildJsonObject{put("messageIds",buildJsonArray{unread.forEach{add(it)}})})}.discard()
    }
    suspend fun saveAndSend(file:File,video:Boolean){
        val saved=ApiClient.upload("chat-library",file,if(video)"video" else "photo").jsonObject
        val mediaId=saved.str("id")
        if(mediaId.isBlank())error("Media was saved but could not be added to the conversation.")
        ApiClient.request("conversations/$id/library-images",HttpMethod.Post,obj("photoId" to mediaId))
        load()
    }
    fun upload(file:File,video:Boolean=false){vm.runTask{try{saveAndSend(file,video)}finally{file.delete()}}}
    var quickieCaptureFile by remember { mutableStateOf<File?>(null) }
    fun sendCapturedQuickie(saved:Boolean) {
        val file=quickieCaptureFile
        quickieCaptureFile=null
        if(saved && file!=null && file.length()>0L)vm.runTask {
            try {
                val maxBytes=if(file.extension=="mp4")30L*1024*1024 else 8L*1024*1024
                if(file.length()>maxBytes)error("Quickie is too large. Maximum ${if(file.extension=="mp4")"30 MB for video" else "8 MB for photos"}.")
                ApiClient.upload("conversations/$id/view-once",file,"media")
                load()
            }finally { file.delete() }
        } else file?.delete()
    }
    val quickieCameraPhoto=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){saved->sendCapturedQuickie(saved)}
    val quickieCameraVideo=rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()){saved->sendCapturedQuickie(saved)}
    fun captureQuickie(video:Boolean){
        val dir=File(context.cacheDir,"camera").apply{mkdirs()}
        val file=File(dir,"quickie-${System.currentTimeMillis()}.${if(video)"mp4" else "jpg"}")
        quickieCaptureFile=file
        val uri=FileProvider.getUriForFile(context,"${context.packageName}.files",file)
        if(video)quickieCameraVideo.launch(uri)else quickieCameraPhoto.launch(uri)
    }
    var quickieCaptureVideo by remember { mutableStateOf(false) }
    val quickieCameraPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(granted)captureQuickie(quickieCaptureVideo)else vm.error.value="Camera permission is required to record a Quickie."
    }
    fun startQuickieCapture(video:Boolean){
        quickiePicker=false
        quickieCaptureVideo=video
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)captureQuickie(video)
        else quickieCameraPermission.launch(Manifest.permission.CAMERA)
    }
    val quickieVideoPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->uri?.let{vm.runTask{uploadFileFromUri(context,it,"conversations/$id/view-once","media");load()}}}
    val quickiePhotoPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->uri?.let{vm.runTask{uploadFileFromUri(context,it,"conversations/$id/view-once","media");load()}}}
    val photoPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()){uris->if(uris.isNotEmpty()){pendingChatPhotos=uris.take(10);if(uris.size>10)vm.error.value="Only the first 10 images were selected."}}
    val videoPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->uri?.let{vm.runTask{saveAndSendUri(context,it,id);load()}}}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){saved->val file=cameraFile;cameraFile=null;if(saved&&file!=null)upload(file)else file?.delete()}
    val cameraVideo=rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()){saved->val file=cameraVideoFile;cameraVideoFile=null;if(saved&&file!=null&&file.length()>0L)upload(file,true)else file?.delete()}
    fun openCamera(){val dir=File(context.cacheDir,"camera").apply{mkdirs()};val file=File(dir,"chat-${System.currentTimeMillis()}.jpg");cameraFile=file;camera.launch(FileProvider.getUriForFile(context,"${context.packageName}.files",file))}
    fun openVideoCamera(){val dir=File(context.cacheDir,"camera").apply{mkdirs()};val file=File(dir,"chat-${System.currentTimeMillis()}.mp4");cameraVideoFile=file;cameraVideo.launch(FileProvider.getUriForFile(context,"${context.packageName}.files",file))}
    var captureVideo by remember{mutableStateOf(false)}
    val cameraPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted){if(captureVideo)openVideoCamera()else openCamera()}else vm.error.value="Camera permission is required to capture media."}
    fun startCamera(video:Boolean){cameraChoice=false;captureVideo=video;if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){if(video)openVideoCamera()else openCamera()}else cameraPermission.launch(Manifest.permission.CAMERA)}
    LaunchedEffect(id){
        runCatching{refreshRequest();load()}.discard()
        while(true){
            delay(4_000)
            runCatching{
                if(requestStatus=="REQUESTED" && requesterId!=vm.user.value?.str("id")) return@runCatching
                val latest=ApiClient.request("conversations/$id/messages").jsonArray
                if(latest!=messages){
                    val previousIds=messages.map{it.jsonObject.str("id")}.toSet()
                    val newIncoming=latest.map{it.jsonObject}.filter{
                        it.str("id") !in previousIds && it.str("senderId")!=vm.user.value?.str("id")
                    }.map{it.str("id")}.filter{it.isNotBlank()}
                    messages=latest
                    if(newIncoming.isNotEmpty()){
                        runCatching{ApiClient.request("conversations/$id/read",HttpMethod.Post,buildJsonObject{
                            put("messageIds",buildJsonArray{newIncoming.forEach{add(it)}})
                        })}.discard()
                    }
                }
            }.discard()
        }
    }
    LaunchedEffect(messages.size){if(messages.isNotEmpty())listState.scrollToItem(messages.lastIndex)}
    viewedProfile?.let { profileId -> ProfileScreen(vm,profileId,reportConversationId=id){viewedProfile=null};return }
    Column(Modifier.fillMaxSize().imePadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(back){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back",tint=Color.White)}
            Avatar(other?.strOrNull("photo"),Modifier.size(46.dp).clickable { viewedProfile=other?.strOrNull("userId")?:other?.strOrNull("id") })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){Text(other?.str("displayName")?:"Chat",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis);if(pulseExpiresAt?.let{pulseRemainingSeconds(it,pulseClock,0L)>0}==true)Icon(Icons.Default.GraphicEq,"Active Pulse",tint=Electric,modifier=Modifier.size(20.dp))};other?.strOrNull("distance").visibleProfileValue()?.let{Text(it,color=Lavender,style=MaterialTheme.typography.bodySmall)};Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){Box(Modifier.size(8.dp).background(if(other?.bool("online")==true)Color(0xFF43D17A)else Color.Gray,CircleShape));Text(if(other?.bool("online")==true)"Online" else "Offline",color=Muted,style=MaterialTheme.typography.bodySmall)}}
    IconButton(onClick={reportContentType="CHAT";reportContentId=null;safety=true},enabled=!other?.strOrNull("userId").isNullOrBlank() || !other?.strOrNull("id").isNullOrBlank()){Icon(Icons.Default.Flag,"Chat safety options",tint=Color(0xFFFFB4AB))}
        }
        val streakStatus=chatStreak?.strOrNull("status")
        if(requestStatus!="REQUESTED"&&(streakStatus=="active"||streakStatus=="approaching")){
            val approaching=streakStatus=="approaching"
            Row(Modifier.fillMaxWidth().padding(horizontal=14.dp, vertical=4.dp).background(if(approaching)Color(0x332E2817)else Color(0x332E201B),RoundedCornerShape(12.dp)).border(1.dp,if(approaching)Color(0x66FFCC6B)else Color(0x66FF9954),RoundedCornerShape(12.dp)).padding(horizontal=14.dp,vertical=11.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Text("🔥",fontSize=20.sp)
                Text(if(approaching)"You and ${other?.str("displayName")?:"them"} are one day away from a chat streak! Keep it up" else "You and ${other?.str("displayName")?:"them"} are on a ${chatStreak?.int("days")?:0} day Streak! Keep it up",color=if(approaching)Color(0xFFFFE8B3)else Color(0xFFFFE2C2),style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.SemiBold)
            }
        }
        if(isIncomingRequest){
            Column(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp).background(Raised,RoundedCornerShape(14.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text("Message request",color=Lavender,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
                Text("Preview the message before deciding whether to chat.",color=Color.White)
                val firstMessage=messages.firstOrNull()?.jsonObject
                if(firstMessage!=null){
                    Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha=.22f),RoundedCornerShape(10.dp)).padding(11.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Text(when{firstMessage.bool("viewOnce")->"Quickie 😈";firstMessage.str("kind").uppercase() in setOf("IMAGE","GIF")->"Photo";firstMessage.str("kind").uppercase()=="VIDEO"->"Video";firstMessage.str("kind").uppercase()=="VOICE"->"Voice note";else->firstMessage.str("body").ifBlank{"Message"}},color=Color.White,maxLines=4,overflow=TextOverflow.Ellipsis)
                        Text(chatMessageTimestamp(firstMessage.str("createdAt")),color=Muted,style=MaterialTheme.typography.labelSmall)
                    }
                }else Text("Loading message preview…",color=Muted)
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Button(onClick={if(!responding){responding=true;vm.runTask{try{
                        ApiClient.request("conversations/$id/accept",HttpMethod.Post)
                        requestStatus="ACTIVE";refreshRequest();load()
                    }finally{responding=false}}}},enabled=!responding,modifier=Modifier.weight(1f)){Text("Accept")}
                    OutlinedButton(onClick={if(!responding){responding=true;vm.runTask{try{
                        ApiClient.request("conversations/$id/decline",HttpMethod.Post)
                        requestStatus="DECLINED";back()
                    }finally{responding=false}}}},enabled=!responding,modifier=Modifier.weight(1f)){Text("Decline")}
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(12.dp),
            reverseLayout = false
        ) {
            items(messages.size) { i ->
                MessageBubble(
                    messages[i].jsonObject,
                    vm.user.value?.str("id"),
                    canSeeReadReceipts = vm.entitlements.value?.bool("readReceipts") == true, // Server also filters reads by entitlement and recipient privacy.
                    openGallery = { galleryId ->
                        vm.runTask {
                            openedGalleryOwnerId = messages.firstOrNull { it.jsonObject.str("body") == "GALLERY_SHARE:$galleryId" }?.jsonObject?.strOrNull("senderId")
                            openedGallery = ApiClient.request("private-galleries/$galleryId/view").jsonObject
                        }
                    },
                    openOnce = { messageId ->
                        vm.runTask {
                            val media = ApiClient.openOnce(id, messageId)
                            openedQuickie = media
                            openedQuickieMessage = messages.firstOrNull { it.jsonObject.str("id") == messageId }?.jsonObject
                            load()
                        }
                    },
                    reply = { message -> replyingTo = message },
                    react = { message, emoji -> vm.runTask {
                        ApiClient.request("conversations/$id/messages/${message.str("id")}/reactions",HttpMethod.Post,buildJsonObject{put("emoji",emoji)})
                        load()
                    } },
                    report = { message -> if(message.str("senderId")!=vm.user.value?.str("id")){reportContentType="CHAT_MESSAGE";reportContentId=message.str("id");reportOpen=true} }
                )
            }
        }
        replyingTo?.let { original ->
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp).background(Raised,RoundedCornerShape(12.dp)).padding(10.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text("Replying to message",color=Lavender,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelMedium)
                    Text(replySnippet(original),maxLines=2,overflow=TextOverflow.Ellipsis,color=Color.White)
                }
                IconButton({replyingTo=null}){Icon(Icons.Default.Close,"Cancel reply",tint=Muted)}
            }
        }
        if(!creatorAnnouncement && remoteTyping) Text("Typing"+ ".".repeat(typingDots),color=Lavender,style=MaterialTheme.typography.labelMedium,modifier=Modifier.padding(start=18.dp,bottom=4.dp))
        if(creatorAnnouncement){
            Text("The Creator announcement · Read only",color=Lavender,modifier=Modifier.padding(16.dp))
        }else if(!isIncomingRequest){
        Row(Modifier.padding(8.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton({attach=true}){Icon(Icons.Default.AddCircle,"Attachments",tint=Lavender)}
            OutlinedTextField(text,{text=it},Modifier.weight(1f),placeholder={Text("Message",color=Muted)})
            IconButton({
                val body=text.trim()
                if(body.isNotEmpty()){
                    val target=replyingTo?.strOrNull("id")
                    text="";replyingTo=null
                    vm.runTask{
                        ApiClient.request("conversations/$id/messages",HttpMethod.Post,buildJsonObject{
                            put("body",body);put("kind","TEXT");if(target!=null)put("replyToId",target)
                        })
                        load()
                    }
                }
            }){Icon(Icons.AutoMirrored.Filled.Send,"Send",tint=HotPink)}
        }
        if(!creatorAnnouncement && !isIncomingRequest) TextButton(onClick={safety=true},modifier=Modifier.align(Alignment.CenterHorizontally)){Text("Block or report",color=Color(0xFFFFB4AB))}
        }
    }
    if(pendingChatPhotos.isNotEmpty())AlertDialog(
        onDismissRequest={if(!sendingChatPhotos)pendingChatPhotos=emptyList()},
        title={Text("Send ${pendingChatPhotos.size} photo${if(pendingChatPhotos.size==1)"" else "s"}?")},
        text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("Review your selection. Remove any photo before sending.",color=Muted)
            LazyColumn(Modifier.heightIn(max=340.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                items(pendingChatPhotos.size){index->
                    val uri=pendingChatPhotos[index]
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        AsyncImage(uri,null,Modifier.size(76.dp).clip(RoundedCornerShape(10.dp)),contentScale=ContentScale.Crop)
                        Text("Photo ${index+1}",Modifier.weight(1f))
                        IconButton({pendingChatPhotos=pendingChatPhotos.filterIndexed{i,_->i!=index}},enabled=!sendingChatPhotos){
                            Icon(Icons.Default.Close,"Remove photo")
                        }
                    }
                }
            }
            if(sendingChatPhotos)LinearProgressIndicator(Modifier.fillMaxWidth())
        }},
        dismissButton={TextButton({pendingChatPhotos=emptyList()},enabled=!sendingChatPhotos){Text("Cancel")}},
        confirmButton={TextButton(onClick={
            if(!sendingChatPhotos){
                val selection=pendingChatPhotos.toList()
                sendingChatPhotos=true
                vm.runTask{
                    try{
                        selection.forEach{saveAndSendUri(context,it,id)}
                        pendingChatPhotos=emptyList()
                        load()
                    }finally{sendingChatPhotos=false}
                }
            }
        },enabled=!sendingChatPhotos&&pendingChatPhotos.isNotEmpty()){Text(if(sendingChatPhotos)"Sending…" else "Send ${pendingChatPhotos.size}")}}
    )
    if(attach)AttachmentSheet(dismiss={attach=false},vm=vm,send={body->vm.runTask{ApiClient.request("conversations/$id/messages",HttpMethod.Post,obj("body" to body,"kind" to "TEXT"));load()}},camera={attach=false;cameraChoice=true},photo={attach=false;mediaChoice=true},myMedia={attach=false;myMediaQuickie=false;myMediaOpen=true},privateGallery={attach=false;chooseGallery=true},quickie={attach=false;quickiePicker=true},voiceNote={attach=false;voiceNoteComposer=true})
    if(voiceNoteComposer)VoiceNoteComposerDialog(dismiss={voiceNoteComposer=false},send={file->ApiClient.upload("conversations/$id/voice-notes",file,"audio");runCatching{load()}.discard()})
    if(reportOpen){
        val subjectId=other?.strOrNull("userId")?:other?.strOrNull("id").orEmpty()
        MemberReportDialog(vm,subjectId,other?.strOrNull("displayName")?:"member",conversationId=id,contentType=reportContentType,contentId=reportContentId,onDismiss={reportOpen=false})
    }
    if(cameraChoice)AlertDialog(onDismissRequest={cameraChoice=false},title={Text("Camera Photo or Video")},text={Column{TextButton(onClick={startCamera(false)}){Text("Take photo")};TextButton(onClick={startCamera(true)}){Text("Record video")}}},confirmButton={TextButton(onClick={cameraChoice=false}){Text("Cancel")}})
    if(mediaChoice)AlertDialog(onDismissRequest={mediaChoice=false},title={Text("Photo or Video")},text={Column{TextButton(onClick={mediaChoice=false;photoPicker.launch("image/*")}){Text("Choose photos")};TextButton(onClick={mediaChoice=false;videoPicker.launch("video/*")}){Text("Choose video")}}},confirmButton={TextButton(onClick={mediaChoice=false}){Text("Cancel")}})
    if(myMediaOpen)ChatLibraryPicker(vm=vm,dismiss={myMediaOpen=false},quickie=myMediaQuickie,select={photoId->myMediaOpen=false;vm.runTask{ApiClient.request("conversations/$id/${if(myMediaQuickie)"library-quickie" else "library-images"}",HttpMethod.Post,obj("photoId" to photoId));load()}})
    if(chooseGallery)PrivateGalleryPicker(vm,{chooseGallery=false}){gallery->chooseGallery=false;val userId=other?.strOrNull("userId")?:other?.strOrNull("id");if(userId==null)vm.error.value="This member could not be identified." else vm.runTask{ApiClient.request("private-galleries/${gallery.str("id")}/access",HttpMethod.Post,obj("userId" to userId));load()}}
    openedGallery?.let{SharedGalleryViewer(it,vm,openedGalleryOwnerId){openedGallery=null;openedGalleryOwnerId=null}}
    if(quickiePicker) AlertDialog(onDismissRequest={quickiePicker=false},title={Text("Quickie 😈")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Text("One look. Then it\u0027s gone.");TextButton(onClick={startQuickieCapture(false)}){Icon(Icons.Default.PhotoCamera,null);Text(" Take photo")};TextButton(onClick={startQuickieCapture(true)}){Icon(Icons.Default.Videocam,null);Text(" Record video")};HorizontalDivider();TextButton(onClick={quickiePicker=false;quickiePhotoPicker.launch("image/*")}){Text("Choose photo from gallery")};TextButton(onClick={quickiePicker=false;quickieVideoPicker.launch("video/*")}){Text("Choose video from gallery")};HorizontalDivider();TextButton(onClick={quickiePicker=false;myMediaQuickie=true;myMediaOpen=true}){Icon(Icons.Default.Collections,null);Text(" Choose from My Media")}}},confirmButton={},dismissButton={TextButton(onClick={quickiePicker=false}){Text("Cancel")}})
    openedQuickie?.let { media -> QuickieViewer(media,dismiss={openedQuickie=null},onReport={val message=openedQuickieMessage;openedQuickie=null;if(message!=null&&message.str("senderId")!=vm.user.value?.str("id")){reportContentType="CHAT_MESSAGE";reportContentId=message.str("id");reportOpen=true}}) }
    if(safety)AlertDialog(onDismissRequest={safety=false},title={Text("Safety actions")},text={Text("Block this member or submit a report.")},confirmButton={Column{
        TextButton(onClick={safety=false;vm.runTask{ApiClient.request("blocks",HttpMethod.Post,obj("userId" to (other?.strOrNull("userId")?:other?.str("id"))));back();vm.error.value="Member blocked."}}){Text("Block")}
        TextButton(onClick={safety=false;blockAfterReport=false;reportOpen=true}){Text("Report")}
        TextButton(onClick={safety=false;blockAfterReport=true;reportOpen=true}){Text("Report & block")}
    }},dismissButton={TextButton(onClick={safety=false}){Text("Cancel")}})
}
private fun replySnippet(m:JsonObject):String = when {
    m.bool("viewOnce") -> "Quickie 😈"
    m.str("kind").uppercase() in setOf("IMAGE","GIF") -> "Photo"
    m.str("kind").uppercase()=="VIDEO" -> "Video"
    m.str("kind").uppercase()=="VOICE" -> "Voice note"
    m.str("body").startsWith("LOCATION:") -> "Shared location"
    else -> m.str("body").take(120)
}
@Composable private fun MessageBubble(m:JsonObject,me:String?,canSeeReadReceipts:Boolean=false,openGallery:(String)->Unit={},openOnce:(String)->Unit={},reply:(JsonObject)->Unit={},react:(JsonObject,String)->Unit={_,_->},report:(JsonObject)->Unit={}){
    val mine=m.str("senderId")==me
    val body=m.str("body")
    val kind=m.str("kind").uppercase()
    var menuOpen by remember(m.str("id")){mutableStateOf(false)}
    Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start){
        Column(Modifier.widthIn(max=300.dp).combinedClickable(onClick={},onLongClick={menuOpen=true}).background(if(mine)Electric.copy(alpha=.5f)else Raised,RoundedCornerShape(18.dp)).padding(12.dp)){
            m.strOrNull("replyPreview")?.let { preview ->
                Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha=.2f),RoundedCornerShape(8.dp)).padding(8.dp)){
                    Text("Reply",color=Lavender,style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold)
                    Text(preview,color=Color.White,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(8.dp))
            }
            when {
                m.bool("contentWarning") && !mine && m["contentLocked"]?.jsonPrimitive?.booleanOrNull != false -> Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text("⚠ Potentially sexual content",color=Color.White,fontWeight=FontWeight.Bold)
                    Text("Hidden by your current choice. Update it on the AFTRHRS website, then return here.",color=Color.White)
                }
                m.bool("viewOnce") -> Column(Modifier.clickable(enabled=!mine && !m.bool("opened")){openOnce(m.str("id"))},verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Text("Quickie 😈",color=Lavender,fontWeight=FontWeight.Bold)
                    Text(if(mine)"Sent · One look. Then it's gone." else if(m.bool("opened"))"Already opened" else "Tap to view once",color=Color.White)
                }
                body.startsWith("LOCATION:") -> {
                    val context=LocalContext.current
                    val coords=body.removePrefix("LOCATION:").trim()
                    val parts=coords.split(",")
                    val valid=parts.size==2&&parts.all{it.trim().toDoubleOrNull()!=null}
                    Column(Modifier.clickable(enabled=valid){val uri="geo:0,0?q=${Uri.encode(coords)}".toUri();runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,uri))}.onFailure{runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,"https://www.google.com/maps/search/?api=1&query=${Uri.encode(coords)}".toUri()))}.discard()}}){
                        Text("📍 Shared location",fontWeight=FontWeight.Bold,color=Color.White)
                        Text(if(valid)"Tap to open in Maps" else "Location unavailable",color=Lavender)
                    }
                }
                kind=="IMAGE"||kind=="GIF" -> {
                    var fullScreen by remember(body){mutableStateOf(false)}
                    ProtectedMediaImage(authenticatedImageModel(body),"Chat image",Modifier.fillMaxWidth().heightIn(min=120.dp,max=320.dp).clip(RoundedCornerShape(12.dp)).clickable{fullScreen=true},contentScale=ContentScale.Fit)
                    if(fullScreen) androidx.compose.ui.window.Dialog(onDismissRequest={fullScreen=false},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
                        Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){
                            ProtectedMediaImage(authenticatedImageModel(body),"Full size chat image",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                            IconButton({fullScreen=false},Modifier.align(Alignment.TopEnd).padding(16.dp)){Icon(Icons.Default.Close,"Close image",tint=Color.White)}
                            if(!mine)TextButton(onClick={fullScreen=false;report(m)},modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=24.dp)){Icon(Icons.Default.Report,null,tint=Color.White);Text(" Report this image",color=Color.White)}
                        }
                    }
                }
                kind=="VIDEO" -> {
                    var fullScreen by remember(body){mutableStateOf(false)}
                    var videoUnavailable by remember(body){mutableStateOf(false)}
                    Row(Modifier.clickable{fullScreen=true},verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Default.PlayCircle,null,tint=Lavender)
                        Spacer(Modifier.width(8.dp))
                        Text("Tap to view video",color=Color.White)
                    }
                    if(fullScreen) androidx.compose.ui.window.Dialog(onDismissRequest={fullScreen=false},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
                        Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){
                            if(videoUnavailable) Text("Media unavailable",color=Color.White)
                            else AndroidView(factory={ctx->VideoView(ctx).apply{
                                    val headers=mutableMapOf("X-AFTRHRS-Client" to "AFTRHRS-Native-Android/1.0","Cache-Control" to "no-store")
                                    Network.cookieHeader().takeIf{it.isNotBlank()}?.let{headers["Cookie"]=it}
                                    setVideoURI(Uri.parse(ApiClient.mediaUrl(body)),headers)
                                    setOnPreparedListener{start()}
                                    val videoView=this
                                    setOnErrorListener{_,_,_->videoView.stopPlayback();videoUnavailable=true;true}
                                    val player=this
                                    setMediaController(android.widget.MediaController(ctx).apply{setAnchorView(player)})
                                }},modifier=Modifier.fillMaxWidth().height(420.dp))
                            IconButton({fullScreen=false},Modifier.align(Alignment.TopEnd).padding(16.dp)){Icon(Icons.Default.Close,"Close video",tint=Color.White)}
                            if(!mine)TextButton(onClick={fullScreen=false;report(m)},modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=24.dp)){Icon(Icons.Default.Report,null,tint=Color.White);Text(" Report this video",color=Color.White)}
                        }
                    }
                }
                kind=="VOICE" -> VoiceNotePlayer(body)
                kind=="GALLERY"||body.startsWith("GALLERY_SHARE:") -> Column(Modifier.clickable{body.substringAfter("GALLERY_SHARE:").takeIf{it.isNotBlank()}?.let(openGallery)}){
                    Text("Vault shared",color=Color.White,fontWeight=FontWeight.SemiBold)
                    Text("Tap to open",color=Lavender,style=MaterialTheme.typography.labelSmall)
                }
                else -> SelectionContainer { ChatLinkPreview(body) }
            }
            if(!m.bool("viewOnce")){
                val reactions=m.array("reactions").map{it.jsonObject}
                if(reactions.isNotEmpty()) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    listOf("❤️","🔥","😈","😂","👀","👍").forEach{emoji->
                        val count=reactions.count{it.str("emoji")==emoji}
                        if(count>0) TextButton(onClick={react(m,emoji)},contentPadding=PaddingValues(horizontal=6.dp,vertical=0.dp)){
                            Text("$emoji $count",color=Lavender,style=MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            DropdownMenu(expanded=menuOpen,onDismissRequest={menuOpen=false}){
                if(!m.bool("viewOnce")){
                    Text("React",modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp),fontWeight=FontWeight.Bold)
                    Row(Modifier.padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(2.dp)){
                        listOf("❤️","🔥","😈","😂","👀","👍").forEach{emoji->
                            TextButton(onClick={menuOpen=false;react(m,emoji)},contentPadding=PaddingValues(horizontal=5.dp)){
                                Text(emoji)
                            }
                        }
                    }
                    HorizontalDivider()
                }
                DropdownMenuItem(text={Text("Reply")},onClick={menuOpen=false;reply(m)},leadingIcon={Icon(Icons.AutoMirrored.Filled.Reply,null)})
                if(!mine)DropdownMenuItem(text={Text("Report this message")},onClick={menuOpen=false;report(m)},leadingIcon={Icon(Icons.Default.Report,null)})
            }
            Text(chatMessageTimestamp(m.str("createdAt")), color=Muted, style=MaterialTheme.typography.labelSmall, modifier=Modifier.align(Alignment.End).padding(top=4.dp))
            if(mine){
                val read = canSeeReadReceipts && m.array("reads").isNotEmpty()
                val delivered = m.array("deliveries").isNotEmpty()
                Text(
                    when { read -> "✓✓ Read"; delivered -> "✓ Delivered"; else -> "✓ Sent" },
                    color=if(read)Lavender else Muted,
                    style=MaterialTheme.typography.labelSmall,
                    modifier=Modifier.align(Alignment.End).padding(top=5.dp)
                )
            }
        }
    }
}
@Composable private fun QuickieViewer(media:Pair<ByteArray,String>,dismiss:()->Unit,quickie:Boolean=true,onReport:(()->Unit)?=null){
    val context=LocalContext.current
    val dialogWindow=(LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(dialogWindow,quickie){
        if(quickie)dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose{if(quickie)dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)}
    }
    val video=media.second.startsWith("video/")
    val temp=remember(media){if(video)File.createTempFile("quickie-",".mp4",context.cacheDir).apply{writeBytes(media.first)}else null}
    DisposableEffect(temp){onDispose{temp?.delete()}}
    androidx.compose.ui.window.Dialog(onDismissRequest=dismiss){
        Column(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(18.dp)).padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Text(if(quickie)"Quickie 😈" else "Group media",color=Lavender,fontWeight=FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if(video && temp!=null) AndroidView(factory={ctx->VideoView(ctx).apply{setVideoPath(temp.absolutePath);setOnPreparedListener{it.isLooping=false;start()}}},modifier=Modifier.fillMaxWidth().height(400.dp))
            else {
                val bitmap=remember(media){BitmapFactory.decodeByteArray(media.first,0,media.first.size)?.asImageBitmap()}
                if(bitmap!=null)Image(bitmap,"Quickie",Modifier.fillMaxWidth().heightIn(max=550.dp),contentScale=ContentScale.Fit)
                else Text("Unable to display this media.",color=Muted)
            }
            if(quickie)Text("One look. Then it's gone.",color=Muted)
            onReport?.let { TextButton(onClick=it){Icon(Icons.Default.Report,null);Text(if(video)"Report this video" else "Report this image")} }
            TextButton(onClick=dismiss){Text("Close")}
        }
    }
}

@Composable private fun ChatLinkPreview(body:String){
    val link=remember(body){chatLink(body)}
    if(link==null){Text(body,color=Color.White);return}
    val context=LocalContext.current
    var preview by remember(link){mutableStateOf<JsonObject?>(null)}
    var previewLoading by remember(link){mutableStateOf(true)}
    LaunchedEffect(link){
        previewLoading=true
        preview=runCatching{ApiClient.linkPreview(link)}.getOrNull()
        previewLoading=false
    }
    val parsed=remember(link){link.toUri()}
    val hostname=parsed.host?.removePrefix("www.")?:link
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(body,color=Color.White)
        Row(Modifier.fillMaxWidth().border(1.dp,Lavender.copy(alpha=.4f),RoundedCornerShape(12.dp)).background(Panel.copy(alpha=.55f),RoundedCornerShape(12.dp)).clickable{runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,parsed))}.discard()}.padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            val image=preview?.strOrNull("image")
            if(image!=null)AsyncImage(image,"",Modifier.size(68.dp).clip(RoundedCornerShape(8.dp)),contentScale=ContentScale.Crop)
            else Icon(Icons.Default.Link,null,tint=Lavender,modifier=Modifier.size(28.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Text(preview?.strOrNull("title")?:hostname,color=Color.White,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
                preview?.strOrNull("description")?.takeIf{it.isNotBlank()}?.let{Text(it,color=Muted,style=MaterialTheme.typography.bodySmall,maxLines=3,overflow=TextOverflow.Ellipsis)}
                if(previewLoading) LinearProgressIndicator(Modifier.fillMaxWidth(),color=Lavender)
                else if(preview==null) Text("Preview unavailable",color=Muted,style=MaterialTheme.typography.labelSmall)
                Text(link,color=Muted,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text("Open in browser ↗",color=Lavender,style=MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable private fun SharedGalleryViewer(gallery:JsonObject,vm:AppViewModel,ownerId:String?=null,dismiss:()->Unit){
    val context=LocalContext.current
    val activity=context as? Activity
    val galleryId=gallery.str("id")
    val reportOwnerId=ownerId?:gallery.strOrNull("ownerId")
    val scope=rememberCoroutineScope()
    var captureHandled by remember(galleryId){mutableStateOf(false)}
    var fullScreenPhoto by remember(galleryId){mutableIntStateOf(-1)}
    var reportPhotoId by remember(galleryId){mutableStateOf<String?>(null)}
    val onCapture=rememberUpdatedState {
        if(!captureHandled && galleryId.isNotBlank()){
            captureHandled=true
            dismiss()
            scope.launch {
                runCatching {
                    ApiClient.request("private-galleries/$galleryId/screenshot-revoke",HttpMethod.Post,
                        obj("reason" to "ANDROID_CAPTURE_DETECTED"))
                }.onFailure { vm.error.value="Gallery closed. Could not confirm access revocation; please check your connection." }
            }
        }
    }
    // Detection is best-effort: FLAG_SECURE remains enabled and can suppress
    // screenshot callbacks. Never disable capture prevention to force detection.
    DisposableEffect(activity,galleryId) {
        if(activity==null || galleryId.isBlank()) return@DisposableEffect onDispose {}
        val executor=Executor { task -> Handler(Looper.getMainLooper()).post(task) }
        val screenshotCallback=if(Build.VERSION.SDK_INT>=34) {
            val callback=Activity.ScreenCaptureCallback { onCapture.value.invoke() }
            runCatching { activity.registerScreenCaptureCallback(executor,callback) }.getOrNull()?.let { callback }
        } else null
        val windowManager=activity.getSystemService(WindowManager::class.java)
        val recordingCallback=if(Build.VERSION.SDK_INT>=35 && windowManager!=null) {
            val callback=Consumer<Int> { state ->
                if(state==SCREEN_RECORDING_STATE_VISIBLE) onCapture.value.invoke()
            }
            runCatching { windowManager.addScreenRecordingCallback(executor,callback) }.getOrNull()?.let { callback }
        } else null
        onDispose {
            if(Build.VERSION.SDK_INT>=34 && screenshotCallback!=null) runCatching { activity.unregisterScreenCaptureCallback(screenshotCallback) }.discard()
            if(Build.VERSION.SDK_INT>=35 && recordingCallback!=null) runCatching { windowManager?.removeScreenRecordingCallback(recordingCallback) }.discard()
        }
    }
    BackHandler(onBack={if(fullScreenPhoto>=0)fullScreenPhoto=-1 else dismiss()})
    Column(Modifier.fillMaxSize().background(Panel).navigationBarsPadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(dismiss){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back",tint=Color.White)}
            Text(gallery.strOrNull("title")?:"Shared Vault",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=Color.White)
            IconButton(dismiss){Icon(Icons.Default.Close,"Close",tint=Color.White)}
        }
        val photos=gallery.array("photos")
        Text("${photos.size} photos · Tap a photo to expand",color=Muted,modifier=Modifier.padding(horizontal=20.dp,vertical=4.dp))
        if(photos.isEmpty())Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text("This Vault has no photos.",color=Muted)}
        else LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            items(photos.size,key={index->photos[index].jsonObject.str("id")}){index->
                val photo=photos[index].jsonObject
                if(photo.bool("contentLocked"))Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Raised).padding(18.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Icon(Icons.Default.VisibilityOff,null,tint=Lavender);Text("Sensitive photo hidden",color=Color.White,fontWeight=FontWeight.Bold)
                    Text("Change your sensitive media choice to view this Vault photo.",color=Muted)
                    TextButton(onClick={vm.runTask{runCatching{ApiClient.request("media-consent/link",HttpMethod.Post).jsonObject.str("url")}.onSuccess{PublicLinks.open(context,it){vm.error.value="Unable to open the AFTRHRS website."}}.onFailure{vm.error.value=it.message?:"Unable to open the AFTRHRS website."}}}){Text("Review media preference")}
                }else ProtectedMediaImage(authenticatedImageModel(photo.strOrNull("url")),"Vault photo ${index+1}",Modifier.fillMaxWidth().heightIn(min=220.dp,max=520.dp).clip(RoundedCornerShape(16.dp)).background(Raised).clickable{fullScreenPhoto=index},contentScale=ContentScale.Fit)
            }
        }
    }
    if(fullScreenPhoto>=0){
        val index=fullScreenPhoto
        androidx.compose.ui.window.Dialog(onDismissRequest={fullScreenPhoto=-1},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
            Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center){
                val selectedPhoto=gallery.array("photos").getOrNull(index)?.jsonObject
                if(selectedPhoto?.bool("contentLocked")==true)Column(Modifier.align(Alignment.Center).padding(32.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Icon(Icons.Default.VisibilityOff,null,tint=Lavender);Text("Sensitive photo hidden",color=Color.White,fontWeight=FontWeight.Bold)
                    Text("Change your sensitive media choice to view this Vault photo.",color=Muted)
                    TextButton(onClick={vm.runTask{runCatching{ApiClient.request("media-consent/link",HttpMethod.Post).jsonObject.str("url")}.onSuccess{PublicLinks.open(context,it){vm.error.value="Unable to open the AFTRHRS website."}}.onFailure{vm.error.value=it.message?:"Unable to open the AFTRHRS website."}}}){Text("Review media preference")}
                }else ProtectedMediaImage(authenticatedImageModel(photosImageUrl(gallery,index)),"Full-screen Vault photo",Modifier.fillMaxSize().padding(12.dp),contentScale=ContentScale.Fit)
                IconButton({fullScreenPhoto=-1},Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color.Black.copy(alpha=.62f),CircleShape)){Icon(Icons.Default.Close,"Close full-screen photo",tint=Color.White)}
                if(gallery.array("photos").size>1){
                    IconButton({fullScreenPhoto=(index-1+gallery.array("photos").size)%gallery.array("photos").size},Modifier.align(Alignment.CenterStart).padding(8.dp).background(Color.Black.copy(alpha=.55f),CircleShape)){Icon(Icons.Default.ChevronLeft,"Previous photo",tint=Color.White)}
                    IconButton({fullScreenPhoto=(index+1)%gallery.array("photos").size},Modifier.align(Alignment.CenterEnd).padding(8.dp).background(Color.Black.copy(alpha=.55f),CircleShape)){Icon(Icons.Default.ChevronRight,"Next photo",tint=Color.White)}
                }
                if(reportOwnerId!=null && reportOwnerId!=vm.user.value?.str("id"))TextButton(onClick={
                    reportPhotoId=gallery.array("photos").getOrNull(index)?.jsonObject?.strOrNull("id")
                    fullScreenPhoto=-1
                },modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=54.dp)){
                    Icon(Icons.Default.Report,null,tint=Color.White);Text(" Report this image",color=Color.White)
                }
                Text("${index+1} / ${gallery.array("photos").size}",Modifier.align(Alignment.BottomCenter).padding(bottom=24.dp).background(Color.Black.copy(alpha=.55f),RoundedCornerShape(20.dp)).padding(horizontal=12.dp,vertical=6.dp),color=Color.White)
            }
        }
    }
    reportPhotoId?.let { photoId -> MemberReportDialog(
        vm, reportOwnerId ?: "", "Vault owner", contentType="GALLERY_PHOTO", contentId=photoId,
        onDismiss={reportPhotoId=null},
    ) }
}

private fun photosImageUrl(gallery:JsonObject,index:Int):String?=gallery.array("photos").getOrNull(index)?.jsonObject?.strOrNull("url")

@Composable private fun AttachmentSheet(dismiss:()->Unit,vm:AppViewModel,send:(String)->Unit,camera:()->Unit,photo:()->Unit,myMedia:()->Unit,privateGallery:()->Unit,quickie:()->Unit,voiceNote:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    fun shareLocation(){scope.launch{runCatching{currentLocation(context)}.onSuccess{send("LOCATION:${it.first},${it.second}");dismiss()}.onFailure{vm.error.value=it.message?:"Location could not be shared."}}}
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){result->if(result.values.any{it})shareLocation()else vm.error.value="Location permission is required to share your location."}
    ModalBottomSheet(onDismissRequest=dismiss,containerColor=Panel){Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Share",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
        ListItem(content={Text("Voice note")},supportingContent={Text("Record up to 2 minutes")},leadingContent={Icon(Icons.Default.Mic,null)},modifier=Modifier.clickable(onClick=voiceNote))
        ListItem(content={Text("Quickie 😈")},supportingContent={Text("One look. Then it\u0027s gone.")},leadingContent={Icon(Icons.Default.LocalFireDepartment,null)},modifier=Modifier.clickable(onClick=quickie))
        ListItem(content={Text("Photo or Video")},leadingContent={Icon(Icons.Default.PhotoLibrary,null)},modifier=Modifier.clickable(onClick=photo))
        ListItem(content={Text("Camera Photo or Video")},leadingContent={Icon(Icons.Default.PhotoCamera,null)},modifier=Modifier.clickable(onClick=camera))
        ListItem(content={Text("My Media")},leadingContent={Icon(Icons.Default.Collections,null)},modifier=Modifier.clickable(onClick=myMedia))
        ListItem(content={Text("Share from My Vaults")},leadingContent={Icon(Icons.Default.Collections,null)},modifier=Modifier.clickable(onClick=privateGallery))
        ListItem(content={Text("Share current location")},leadingContent={Icon(Icons.Default.LocationOn,null)},modifier=Modifier.clickable{if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED)shareLocation()else request.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION))})
        Spacer(Modifier.height(14.dp))
    }}
}

private const val voiceNoteMaxDurationMs=120_000
private const val voiceNoteMaxBytes=10L*1024*1024

@Composable private fun VoiceNoteComposerDialog(dismiss:()->Unit,send:suspend(File)->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var recorder by remember{mutableStateOf<MediaRecorder?>(null)}
    var outputFile by remember{mutableStateOf<File?>(null)}
    var recorded by remember{mutableStateOf(false)}
    var recording by remember{mutableStateOf(false)}
    var sending by remember{mutableStateOf(false)}
    var elapsed by remember{mutableLongStateOf(0L)}
    var startedAt by remember{mutableLongStateOf(0L)}
    var error by remember{mutableStateOf<String?>(null)}

    fun finishRecording(autoStopped:Boolean=false){
        val active=recorder?:return
        recorder=null
        val stopped=runCatching{active.stop()}.isSuccess||autoStopped
        runCatching{active.reset()}.discard();runCatching{active.release()}.discard()
        recording=false
        elapsed=(System.currentTimeMillis()-startedAt).coerceAtMost(voiceNoteMaxDurationMs.toLong())
        val file=outputFile
        if(stopped&&file?.exists()==true&&file.length()>0&&file.length()<=voiceNoteMaxBytes){recorded=true;error=null}
        else{file?.delete();outputFile=null;recorded=false;error="The voice note could not be saved. Please try again."}
    }
    fun beginRecording(){
        if(recording||sending)return
        val file=File(context.cacheDir,"voice-note-${System.currentTimeMillis()}.m4a")
        try{
            val active=createVoiceNoteRecorder(context)
            active.setAudioSource(MediaRecorder.AudioSource.MIC)
            active.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            active.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            active.setAudioChannels(1)
            active.setAudioSamplingRate(44_100)
            active.setAudioEncodingBitRate(64_000)
            active.setOutputFile(file.absolutePath)
            active.setMaxDuration(voiceNoteMaxDurationMs)
            active.setMaxFileSize(voiceNoteMaxBytes)
            active.setOnInfoListener{_,what,_->if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED||what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)finishRecording(autoStopped=true)}
            active.prepare();active.start()
            recorder=active;outputFile=file;recorded=false;recording=true;startedAt=System.currentTimeMillis();elapsed=0L;error=null
        }catch(e:Exception){file.delete();error=e.message?:"The microphone could not start."}
    }
    val microphonePermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)beginRecording()else error="Microphone access is required to record a voice note."}
    fun startRecording(){
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)beginRecording()
        else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun cancel(){
        recorder?.let{active->runCatching{active.stop()}.discard();runCatching{active.reset()}.discard();runCatching{active.release()}.discard()}
        recorder=null;recording=false;outputFile?.delete();outputFile=null;dismiss()
    }
    LaunchedEffect(recording){while(recording){elapsed=(System.currentTimeMillis()-startedAt).coerceAtMost(voiceNoteMaxDurationMs.toLong());delay(200)}}
    AlertDialog(onDismissRequest={if(!sending)cancel()},title={Text("Voice note")},text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text(if(recording)"Recording · ${formatVoiceDuration(elapsed)} / 2:00" else if(recorded)"Review your recording before sending." else "Record an audio message up to 2 minutes.",color=Muted)
        if(recording)LinearProgressIndicator(progress={elapsed.toFloat()/voiceNoteMaxDurationMs},modifier=Modifier.fillMaxWidth(),color=Electric)
        if(recorded)outputFile?.let{VoiceNotePlayer(it.absolutePath,localFile=true)}
        if(error!=null)Text(error!!,color=Color(0xFFFF6677),style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
            if(recording)OutlinedButton(onClick={finishRecording()}){Icon(Icons.Default.Stop,null);Text(" Stop")}
            else if(!recorded)ElectricButton(onClick={startRecording()}){Icon(Icons.Default.Mic,null);Text(" Record")}
            else TextButton(onClick={outputFile?.delete();outputFile=null;recorded=false;elapsed=0L;error=null;startRecording()}){Text("Record again")}
        }
    }},dismissButton={TextButton(onClick={cancel()},enabled=!sending){Text("Cancel")}},confirmButton={ElectricButton(onClick={
        val file=outputFile
        if(file!=null&&recorded&&!sending){sending=true;scope.launch{try{send(file);file.delete();outputFile=null;dismiss()}catch(e:Exception){error=e.message?:"Voice note could not be sent."}finally{sending=false}}}
    },enabled=recorded&&!sending&&outputFile!=null){Text(if(sending)"Sending…" else "Send voice note")}})
}

@Composable private fun VoiceNotePlayer(source:String,localFile:Boolean=false){
    val context=LocalContext.current
    var player by remember(source,localFile){mutableStateOf<MediaPlayer?>(null)}
    var preparing by remember(source,localFile){mutableStateOf(false)}
    var playing by remember(source,localFile){mutableStateOf(false)}
    var progress by remember(source,localFile){mutableFloatStateOf(0f)}
    var duration by remember(source,localFile){mutableIntStateOf(0)}
    var error by remember(source,localFile){mutableStateOf<String?>(null)}
    fun play(){
        val current=player
        if(current!=null){runCatching{current.start()}.onSuccess{playing=true;error=null}.onFailure{error="Audio playback failed."};return}
        val created=MediaPlayer()
        try{
            created.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            created.setOnPreparedListener{prepared->duration=prepared.duration.coerceAtLeast(0);preparing=false;playing=true;prepared.start()}
            created.setOnCompletionListener{playing=false;progress=1f}
            created.setOnErrorListener{_,_,_->preparing=false;playing=false;error="This voice note could not be played.";true}
            if(localFile)created.setDataSource(source)else{
                val headers=mutableMapOf("X-AFTRHRS-Client" to "AFTRHRS-Native-Android/1.0")
                Network.cookieHeader().takeIf{it.isNotBlank()}?.let{headers["Cookie"]=it}
                created.setDataSource(context,Uri.parse(ApiClient.mediaUrl(source)),headers)
            }
            player=created;preparing=true;created.prepareAsync()
        }catch(e:Exception){runCatching{created.release()}.discard();preparing=false;error=e.message?:"This voice note could not be played."}
    }
    LaunchedEffect(playing,player){while(playing){val active=player;if(active!=null&&duration>0)progress=(active.currentPosition.toFloat()/duration).coerceIn(0f,1f);delay(200)}}
    DisposableEffect(player){onDispose{player?.release()}}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        IconButton(onClick={if(preparing)return@IconButton;val active=player;if(active?.isPlaying==true){active.pause();playing=false}else play()}){if(preparing)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)else Icon(if(playing)Icons.Default.Pause else Icons.Default.PlayArrow,if(playing)"Pause voice note" else "Play voice note",tint=Lavender)}
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text(if(error!=null)error!! else "Voice note",color=Color.White,style=MaterialTheme.typography.bodyMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
            LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth(),color=Electric)
        }
        if(duration>0)Text(formatVoiceDuration((duration*(if(playing)1f-progress else 1f)).toLong()),color=Muted,style=MaterialTheme.typography.labelSmall)
    }
}

private fun formatVoiceDuration(milliseconds:Long):String{val seconds=(milliseconds.coerceAtLeast(0L)/1000).toInt();return "${seconds/60}:${(seconds%60).toString().padStart(2,'0')}"}

private fun selectedMediaType(context:Context,uri:Uri):String{
    val mime=context.contentResolver.getType(uri)?.lowercase()?.substringBefore(";").orEmpty()
    val displayName=runCatching {
        context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { cursor ->
            if(cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
        }.orEmpty()
    }.getOrDefault("")
    val extension=(displayName.substringAfterLast('.',"").ifBlank {
        android.webkit.MimeTypeMap.getFileExtensionFromUrl(uri.toString())
    }).lowercase()
    return when {
        mime in setOf("video/mp4","video/quicktime","video/webm") -> mime
        mime in setOf("image/jpeg","image/jpg","image/png","image/webp") -> mime
        mime.startsWith("video/") -> ""
        mime.startsWith("image/") -> ""
        else -> when(extension){
            "mp4"->"video/mp4";"mov"->"video/quicktime";"webm"->"video/webm"
            "jpg","jpeg"->"image/jpeg";"png"->"image/png";"webp"->"image/webp"
            else->""
        }
    }
}

private fun mediaExtension(type:String):String=when(type){
    "video/mp4"->"mp4";"video/quicktime"->"mov";"video/webm"->"webm"
    "image/png"->"png";"image/webp"->"webp";else->"jpg"
}

private suspend fun uploadFileFromUri(context:Context,uri:Uri,path:String,field:String="image",fields:Map<String,String> = emptyMap()):JsonElement{
    val type=selectedMediaType(context,uri)
    if(type.isBlank()) error("This media format is not supported. Choose a JPEG, PNG, WebP, MP4, MOV or WebM file.")
    val ext=mediaExtension(type)
    val file=File.createTempFile("aftrhrs-upload-","."+ext,context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: error("The selected media could not be read.")
        if(file.length()==0L) error("The selected media is empty.")
        if(path.endsWith("/view-once")){
            val maxBytes=if(type.startsWith("video/"))30L*1024*1024 else 8L*1024*1024
            if(file.length()>maxBytes) error("Quickie is too large. Maximum ${if(type.startsWith("video/"))"30 MB for video" else "8 MB for photos"}.")
        }
        return ApiClient.upload(path,file,field,fields)
    } finally { file.delete() }
}
private suspend fun saveAndSendUri(context:Context,uri:Uri,conversationId:String){
    val mime=selectedMediaType(context,uri)
    if(mime.isBlank())error("This media format is not supported. Choose a JPEG, PNG, WebP, MP4, MOV or WebM file.")
    val video=mime.startsWith("video/")
    val ext=mediaExtension(mime)
    val file=File.createTempFile("chat-library-upload-","."+ext,context.cacheDir)
    try{
        context.contentResolver.openInputStream(uri)?.use{input->file.outputStream().use{input.copyTo(it)}}?:error("Unable to read selected media.")
        val saved=ApiClient.upload("chat-library",file,if(video)"video" else "photo").jsonObject
        val mediaId=saved.str("id")
        if(mediaId.isBlank())error("Media was saved but could not be sent.")
        ApiClient.request("conversations/$conversationId/library-images",HttpMethod.Post,obj("photoId" to mediaId))
    }finally{file.delete()}
}
@Composable private fun ChatLibraryPicker(vm:AppViewModel,dismiss:()->Unit,quickie:Boolean=false,select:(String)->Unit){
    var photos by remember{mutableStateOf<JsonArray?>(null)}
    var busy by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){vm.runTask{val response=ApiClient.request("chat-library");photos=if(response is JsonArray)response else response.jsonObject.array("items")}}
    AlertDialog(
        onDismissRequest=dismiss,
        title={Text(if(quickie)"Quickie from My Media 😈" else "My Media")},
        text={
            val items=photos
            if(items==null) Box(Modifier.fillMaxWidth().height(120.dp),contentAlignment=Alignment.Center){CircularProgressIndicator()}
            else if(items.isEmpty()) Text("No saved photos or videos yet. Media you send from your device is saved here automatically.")
            else LazyColumn(Modifier.heightIn(max=460.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                items(items.size){index->
                    val photo=items[index].jsonObject
                    val photoId=photo.str("id")
                    Row(Modifier.fillMaxWidth().clickable(enabled=!busy&&photoId.isNotBlank()){busy=true;select(photoId)}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                        if(photo.str("url").endsWith(".mp4")) Box(Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(Raised),contentAlignment=Alignment.Center){Icon(Icons.Default.PlayCircle,"Video",tint=Lavender)} else ProtectedMediaImage(authenticatedImageModel(photo.strOrNull("url")),null,Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)),contentScale=ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                        Text(if(quickie)"Send as Quickie 😈" else if(photo.str("url").endsWith(".mp4"))"Send saved video" else "Send saved photo",color=Color.White)
                    }
                }
            }
        },
        confirmButton={TextButton(onClick=dismiss){Text("Close")}}
    )
}
@Composable private fun PrivateGalleryPicker(vm:AppViewModel,dismiss:()->Unit,select:(JsonObject)->Unit){var galleries by remember{mutableStateOf<JsonArray?>(null)};LaunchedEffect(Unit){vm.runTask{val response=ApiClient.request("private-galleries");galleries=if(response is JsonArray)response else response.jsonObject.array("items")}};AlertDialog(dismiss,title={Text("Share from My Vaults")},text={LazyColumn(Modifier.heightIn(max=420.dp)){val items=galleries;if(items==null)item{CircularProgressIndicator()}else if(items.isEmpty())item{Text("You do not have a vault to share yet.",color=Muted)}else items(items.size){index->val gallery=items[index].jsonObject;ListItem(content={Text(gallery.strOrNull("title")?:gallery.strOrNull("name")?:"My Vault")},supportingContent={Text("${gallery.array("photos").size} photos")},leadingContent={Icon(Icons.Default.Collections,null,tint=Lavender)},modifier=Modifier.clickable{select(gallery)})}}},confirmButton={TextButton(dismiss){Text("Cancel")}})}
private suspend fun currentLocation(context:android.content.Context):Pair<Double,Double> = suspendCancellableCoroutine{cont->val client=LocationServices.getFusedLocationProviderClient(context);try{client.lastLocation.addOnSuccessListener{loc->if(loc!=null)cont.resume(loc.latitude to loc.longitude)else cont.resumeWithException(Exception("Current location is unavailable. Try again outdoors."))}.addOnFailureListener{cont.resumeWithException(it)}}catch(e:SecurityException){cont.resumeWithException(e)}}

private val groupBubblePalette = listOf(
    Color(0xFF5A327A), Color(0xFF285C68), Color(0xFF704055),
    Color(0xFF4A5D35), Color(0xFF68502D), Color(0xFF345A88),
    Color(0xFF714B79), Color(0xFF38665B), Color(0xFF79513F),
    Color(0xFF46517B), Color(0xFF5B6340), Color(0xFF70405F)
)

@Composable private fun GroupChatScreen(vm:AppViewModel,g:JsonObject,back:()->Unit){
    BackHandler(onBack=back)
    val id=g.str("id")
    val me=vm.user.value?.str("id")
    var groupMembers by remember(id){mutableStateOf(g.array("members"))}
    var pendingMembers by remember(id){mutableStateOf(g.array("invited"))}
    var viewedMemberProfile by remember(id){mutableStateOf<String?>(null)}
    var messages by remember(id){mutableStateOf<JsonArray>(JsonArray(emptyList()))}
    var text by remember(id){mutableStateOf("")}
    var replyingTo by remember(id){mutableStateOf<JsonObject?>(null)}
    var groupMenuOpen by remember(id){mutableStateOf<String?>(null)}
    var showGroupReportPicker by remember(id){mutableStateOf(false)}
    var reportTargetId by remember(id){mutableStateOf<String?>(null)}
    var groupSafetyChoiceOpen by remember(id){mutableStateOf(false)}
    var groupBlockAfterReport by remember(id){mutableStateOf(false)}
    var groupReportContentType by remember(id){mutableStateOf("CHAT")}
    var groupReportContentId by remember(id){mutableStateOf<String?>(null)}
    var openedGroupMediaMessage by remember(id){mutableStateOf<JsonObject?>(null)}
    var openedGallery by remember{mutableStateOf<JsonObject?>(null)}
    var openedGroupMedia by remember{mutableStateOf<Pair<ByteArray,String>?>(null)}
    var openedGroupQuickie by remember{mutableStateOf(false)}
    var groupAttachments by remember{mutableStateOf(false)}
    var groupVaultPicker by remember{mutableStateOf(false)}
    var showGroupMenu by remember{mutableStateOf(false)}
    var groupTitle by remember(id){mutableStateOf(g.str("title"))}
    var groupPhoto by remember(id){mutableStateOf(g.strOrNull("photoUrl"))}
    var editingGroup by remember{mutableStateOf(false)}
    var proposedTitle by remember{mutableStateOf(g.str("title"))}
    var savingGroup by remember{mutableStateOf(false)}
    suspend fun refreshGroupMembers(){
        val latest=ApiClient.request("group-chats").jsonArray.firstOrNull{it.jsonObject.str("id")==id}?.jsonObject
        if(latest!=null){groupMembers=latest.array("members");pendingMembers=latest.array("invited")}
    }
    val context=LocalContext.current
    val groupPhotoPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)vm.runTask{
            savingGroup=true
            try{
                val uploaded=uploadFileFromUri(context,uri,"group-chats/$id/photo","photo")
                val latest=ApiClient.request("group-chats").jsonArray.firstOrNull{it.jsonObject.str("id")==id}?.jsonObject
                groupPhoto=latest?.strOrNull("photoUrl") ?: uploaded.jsonObject.strOrNull("photoUrl")
                if(groupPhoto.isNullOrBlank())error("The photo was uploaded, but the group picture was not returned. Please try again.")
            }finally{savingGroup=false}
        }
    }
    var groupUploadQuickie by remember{mutableStateOf(false)}
    var confirmLeave by remember{mutableStateOf(false)}
    var leaving by remember{mutableStateOf(false)}
    val deleteGroupInstead = groupMembers.mapNotNull{it.jsonObject.strOrNull("id")}.distinct().let{it.size==1&&it[0]==me}
    val listState=rememberLazyListState()
    suspend fun load(){messages=ApiClient.request("group-chats/$id/messages").jsonArray;val unread=messages.map{it.jsonObject}.filter{it.str("senderId")!=me}.map{it.str("id")}.filter{it.isNotBlank()};if(unread.isNotEmpty())runCatching{ApiClient.request("group-chats/$id/read",HttpMethod.Post,buildJsonObject{put("messageIds",buildJsonArray{unread.forEach{add(it)}})})}.discard()}
    val groupMediaPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
        if(uri!=null)vm.runTask{uploadFileFromUri(context,uri,"group-chats/$id/media","media",if(groupUploadQuickie)mapOf("viewOnce" to "true")else emptyMap());load()}
    }
    LaunchedEffect(id){if(g.str("status")=="ACCEPTED"){
        runCatching{load()}.discard()
        while(true){delay(4_000);runCatching{load()}.discard()}
    }}
    LaunchedEffect(messages.size){if(messages.isNotEmpty())listState.scrollToItem(messages.lastIndex)}
    val groupTypingRevision = Presence.typingRevision.intValue
    var groupRemoteTyping by remember(id) { mutableStateOf(false) }
    var groupTypingName by remember(id) { mutableStateOf("Someone") }
    LaunchedEffect(id, groupTypingRevision) {
        groupRemoteTyping = Presence.typingConversation.value == id
        if (groupRemoteTyping) {
            val sender = Presence.typingUserId.value
            groupTypingName = g.array("members").map { it.jsonObject }
                .firstOrNull { it.str("id") == sender }?.str("name")?.takeIf { it.isNotBlank() } ?: "Someone"
            delay(3_500)
            groupRemoteTyping = false
        }
    }
    LaunchedEffect(id, text) {
        if (text.isNotBlank()) {
            Presence.sendTyping(id, true, me)
            delay(1_600)
            Presence.sendTyping(id, false, me)
        } else Presence.sendTyping(id, false, me)
    }
    DisposableEffect(id) { onDispose { Presence.sendTyping(id, false, me) } }
    val participants=remember(messages,g){
        (g.array("members").map{it.jsonObject.str("id")}+
            messages.map{it.jsonObject.str("senderId")}).filter{it.isNotBlank()}.distinct().sorted()
    }
    val memberColors=remember(participants){
        participants.mapIndexed{index,userId->userId to groupBubblePalette[index%groupBubblePalette.size]}.toMap()
    }
    Column(Modifier.fillMaxSize().imePadding()){
        if (groupRemoteTyping) Text("$groupTypingName is typing…", color=Lavender, modifier=Modifier.padding(horizontal=18.dp, vertical=4.dp), style=MaterialTheme.typography.labelSmall)
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(back){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")}
            if(!groupPhoto.isNullOrBlank())Avatar(groupPhoto,Modifier.size(42.dp).clickable{if(g.str("status")=="ACCEPTED")editingGroup=true})
            else Icon(Icons.Default.Groups,null,tint=Lavender,modifier=Modifier.size(42.dp).clickable{if(g.str("status")=="ACCEPTED")editingGroup=true})
            Spacer(Modifier.width(8.dp))
            Text(groupTitle,Modifier.weight(1f).clickable{if(g.str("status")=="ACCEPTED")editingGroup=true},color=Color.White,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge,maxLines=1)
            Box{
                IconButton({showGroupMenu=true}){Icon(Icons.Default.Groups,"Group options",tint=Lavender)}
                DropdownMenu(expanded=showGroupMenu,onDismissRequest={showGroupMenu=false}){
                    if(g.str("status")=="ACCEPTED")DropdownMenuItem(text={Text("Edit group name and photo")},onClick={showGroupMenu=false;proposedTitle=groupTitle;editingGroup=true})
                    if(g.str("status")=="ACCEPTED")DropdownMenuItem(text={Text("Report or block a member")},onClick={showGroupMenu=false;showGroupReportPicker=true})
                    DropdownMenuItem(text={Text(if(deleteGroupInstead)"Delete group" else "Leave group",color=Color(0xFFFF777E))},onClick={showGroupMenu=false;confirmLeave=true})
                }
            }
        }
        if(g.str("status")=="PENDING"){
            Row(Modifier.padding(12.dp).glassCard()){
                ElectricButton({vm.runTask{ApiClient.request("group-chats/$id/respond",HttpMethod.Post,obj("action" to "accept"));back()}},Modifier.weight(1f)){Text("Accept")}
                Spacer(Modifier.width(8.dp))
                OutlinedButton({vm.runTask{ApiClient.request("group-chats/$id/respond",HttpMethod.Post,obj("action" to "decline"));back()}},Modifier.weight(1f)){Text("Decline")}
            }
        }else{
            LazyColumn(Modifier.weight(1f),state=listState,contentPadding=PaddingValues(12.dp)){
                items(messages.size){i->
                    val m=messages[i].jsonObject
                    val sender=m.str("senderId")
                    val mine=sender==me
                    val bubbleColor=memberColors[sender]?:Raised
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start){
                        Column(Modifier.widthIn(max=300.dp)){
                            Text(m.str("senderName"),color=bubbleColor.copy(alpha=1f),style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold)
                            Column(Modifier.fillMaxWidth().combinedClickable(onClick={},onLongClick={groupMenuOpen=m.str("id")}).background(bubbleColor,RoundedCornerShape(18.dp)).padding(12.dp)){
                                m.strOrNull("replyPreview")?.let{preview->
                                    Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha=.2f),RoundedCornerShape(8.dp)).padding(8.dp)){
                                        Text("Reply",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelSmall,color=Color.White)
                                        Text(preview,maxLines=2,overflow=TextOverflow.Ellipsis,color=Color.White)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                                when{
                                    m.bool("contentWarning") && !mine && m["contentLocked"]?.jsonPrimitive?.booleanOrNull != false -> Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                                        Text("⚠ Potentially sexual content",color=Color.White,fontWeight=FontWeight.Bold)
                                        Text("Hidden by your current choice. Update it on the AFTRHRS website, then return here.",color=Color.White)
                                    }
                                    m.bool("viewOnce")->Text(if(mine)"Quickie 😈 sent" else "Quickie 😈 · View once",color=Color.White)
                                    m.str("kind").uppercase() in setOf("IMAGE","GIF","VIDEO")->Row(Modifier.fillMaxWidth().clickable(enabled=!(m.bool("viewOnce")&&(mine||m.bool("opened")))){vm.runTask{openedGroupMedia=ApiClient.groupMedia(id,m.str("id"));openedGroupMediaMessage=m;openedGroupQuickie=m.bool("viewOnce");if(m.bool("viewOnce"))load()}},verticalAlignment=Alignment.CenterVertically){Icon(if(m.str("kind").uppercase()=="VIDEO")Icons.Default.PlayCircle else Icons.Default.Photo,null,tint=Color.White);Spacer(Modifier.width(8.dp));Text(when{m.bool("viewOnce")&&mine->"Quickie 😈 sent · One view";m.bool("viewOnce")&&m.bool("opened")->"Quickie 😈 already opened";m.bool("viewOnce")->"Quickie 😈 · Tap to view once";m.str("kind").uppercase()=="VIDEO"->"Tap to view video";else->"Tap to view photo"},color=Color.White)}
                                    else->SelectionContainer { Text(m.str("body"),color=Color.White) }
                                }
                            }
                            if(!m.bool("viewOnce")){
                                val reactions=m.array("reactions").map{it.jsonObject}
                                if(reactions.isNotEmpty()) Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){
                                    listOf("❤️","🔥","😈","😂","👀","👍").forEach{emoji->
                                        val count=reactions.count{it.str("emoji")==emoji}
                                        if(count>0) TextButton(onClick={vm.runTask{
                                            ApiClient.request("group-chats/$id/messages/${m.str("id")}/reactions",HttpMethod.Post,buildJsonObject{put("emoji",emoji)})
                                            messages=ApiClient.request("group-chats/$id/messages").jsonArray
                                        }},contentPadding=PaddingValues(horizontal=5.dp)){Text("$emoji $count",color=Lavender)}
                                    }
                                }
                            }
                            DropdownMenu(expanded=groupMenuOpen==m.str("id"),onDismissRequest={groupMenuOpen=null}){
                                if(!m.bool("viewOnce")){
                                    Text("React",modifier=Modifier.padding(12.dp),fontWeight=FontWeight.Bold)
                                    Row(Modifier.padding(horizontal=8.dp)){
                                        listOf("❤️","🔥","😈","😂","👀","👍").forEach{emoji->
                                            TextButton(onClick={groupMenuOpen=null;vm.runTask{
                                                ApiClient.request("group-chats/$id/messages/${m.str("id")}/reactions",HttpMethod.Post,buildJsonObject{put("emoji",emoji)})
                                                messages=ApiClient.request("group-chats/$id/messages").jsonArray
                                            }},contentPadding=PaddingValues(horizontal=5.dp)){Text(emoji)}
                                        }
                                    }
                                    HorizontalDivider()
                                }
                                DropdownMenuItem(text={Text("Reply")},onClick={groupMenuOpen=null;replyingTo=m})
                                if(!mine)DropdownMenuItem(text={Text("Report this message")},onClick={groupMenuOpen=null;reportTargetId=sender;groupSafetyChoiceOpen=false;groupBlockAfterReport=false;groupReportContentType="CHAT_MESSAGE";groupReportContentId=m.str("id")})
                            }
                            Text(chatMessageTimestamp(m.str("createdAt")), color=Muted, style=MaterialTheme.typography.labelSmall, modifier=Modifier.align(Alignment.End).padding(top=4.dp))
                            if(mine) {
                                val reads=m.int("readCount");val delivered=m.int("deliveredCount");val recipients=m.int("recipientCount")
                                Text(when{reads>0->"✓✓ Read $reads${if(recipients>0)"/$recipients" else ""}";delivered>0&&recipients>0->"✓ Delivered $delivered/$recipients";else->"✓ Sent"}, color=if(reads>0)Lavender else Muted, style=MaterialTheme.typography.labelSmall, modifier=Modifier.align(Alignment.End).padding(top=4.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            replyingTo?.let{original->
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp).background(Raised,RoundedCornerShape(12.dp)).padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text("Replying to ${original.str("senderName")}",color=Lavender,fontWeight=FontWeight.Bold)
                        Text(replySnippet(original),maxLines=2,overflow=TextOverflow.Ellipsis,color=Color.White)
                    }
                    IconButton({replyingTo=null}){Icon(Icons.Default.Close,"Cancel reply")}
                }
            }
            Row(Modifier.padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                IconButton({groupAttachments=true}){Icon(Icons.Default.AddCircle,"Attachments",tint=Lavender)}
                OutlinedTextField(text,{text=it},Modifier.weight(1f),placeholder={Text("Message")})
                IconButton({
                    val body=text.trim()
                    if(body.isNotBlank()){
                        val target=replyingTo?.strOrNull("id")
                        text="";replyingTo=null
                        vm.runTask{
                            ApiClient.request("group-chats/$id/messages",HttpMethod.Post,buildJsonObject{
                                put("body",body)
                                if(target!=null)put("replyToId",target)
                            })
                            load()
                        }
                    }
                }){Icon(Icons.AutoMirrored.Filled.Send,"Send")}
            }
        }
    }
    if(editingGroup)AlertDialog(onDismissRequest={if(!savingGroup)editingGroup=false},
        title={Text("Edit group")},
        text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
            OutlinedTextField(proposedTitle,{proposedTitle=it.take(60)},label={Text("Group name")},singleLine=true,modifier=Modifier.fillMaxWidth())
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                if(!groupPhoto.isNullOrBlank())Avatar(groupPhoto,Modifier.size(58.dp))
                else Icon(Icons.Default.Groups,null,tint=Lavender,modifier=Modifier.size(58.dp))
                OutlinedButton(onClick={groupPhotoPicker.launch("image/*")},enabled=!savingGroup){Text("Change picture")}
            }
            Text("All accepted participants can change the group name and picture.",color=Muted,style=MaterialTheme.typography.bodySmall)
            GroupMemberEditor(
                vm=vm,
                groupId=id,
                creatorId=g.str("creatorId"),
                currentUserId=me,
                members=groupMembers,
                pending=pendingMembers,
                openProfile={viewedMemberProfile=it},
                refreshMembers={refreshGroupMembers()}
            )
        }},
        confirmButton={TextButton(onClick={vm.runTask{
            savingGroup=true
            try{
                val updated=ApiClient.request("group-chats/$id",HttpMethod.Patch,obj("title" to proposedTitle.trim())).jsonObject
                groupTitle=updated.str("title")
                editingGroup=false
            }finally{savingGroup=false}
        }},enabled=!savingGroup&&proposedTitle.trim().length in 2..60){Text("Save")}},
        dismissButton={TextButton({editingGroup=false},enabled=!savingGroup){Text("Cancel")}}
    )
    viewedMemberProfile?.let{profileId->
        androidx.compose.ui.window.Dialog(
            onDismissRequest={viewedMemberProfile=null},
            properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)
        ){
            Surface(Modifier.fillMaxSize(),color=Color(0xFF090A10)){
                ProfileScreen(vm,profileId,reportGroupId=id){viewedMemberProfile=null}
            }
        }
    }
    if(showGroupReportPicker) AlertDialog(
        onDismissRequest={showGroupReportPicker=false},
        title={Text("Report a group member")},
        text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())){
            Text("Choose the member you want to report or block. Reports include this group as context.",color=Muted)
            groupMembers.map { it.jsonObject }.filter { it.str("id") != me }.forEach { member ->
                TextButton(onClick={reportTargetId=member.str("id");groupSafetyChoiceOpen=true;showGroupReportPicker=false},modifier=Modifier.fillMaxWidth()) {
                    Text(member.str("name"),modifier=Modifier.fillMaxWidth())
                }
            }
        }},
        confirmButton={TextButton(onClick={showGroupReportPicker=false}){Text("Cancel")}},
    )
    reportTargetId?.let { subjectId ->
        val subjectName=groupMembers.map{it.jsonObject}.firstOrNull{it.str("id")==subjectId}?.str("name")?:"member"
        if(groupSafetyChoiceOpen) AlertDialog(
            onDismissRequest={groupSafetyChoiceOpen=false;reportTargetId=null},
            title={Text("Safety options for $subjectName")},
            text={Text("Choose how you want to handle this member in the group chat.")},
            confirmButton={Column {
                TextButton(onClick={groupSafetyChoiceOpen=false;groupBlockAfterReport=false}){Text("Report member")}
                TextButton(onClick={groupSafetyChoiceOpen=false;vm.runTask{try{ApiClient.request("blocks",HttpMethod.Post,obj("userId" to subjectId));vm.error.value="Member blocked."}catch(e:Exception){vm.error.value=e.localizedMessage?:"Could not block member."};reportTargetId=null}}){Text("Block member",color=Color(0xFFFF777E))}
                TextButton(onClick={groupSafetyChoiceOpen=false;groupBlockAfterReport=true}){Text("Report & block")}
            }},
            dismissButton={TextButton(onClick={groupSafetyChoiceOpen=false;reportTargetId=null}){Text("Cancel")}},
        )
        else MemberReportDialog(vm,subjectId,subjectName,groupId=id,blockAfterReport=groupBlockAfterReport,contentType=groupReportContentType,contentId=groupReportContentId,onDismiss={reportTargetId=null;groupBlockAfterReport=false;groupReportContentType="CHAT";groupReportContentId=null})
    }
    if(confirmLeave)AlertDialog(
        onDismissRequest={if(!leaving)confirmLeave=false},
        title={Text(if(deleteGroupInstead)"Delete group?" else "Leave group?")},
        text={Text(if(deleteGroupInstead)"You are the only remaining member. Deleting this group permanently removes its messages and shared media." else "You will leave this group chat and stop receiving its messages.")},
        dismissButton={TextButton({confirmLeave=false},enabled=!leaving){Text("Cancel")}},
        confirmButton={TextButton({if(!leaving){leaving=true;vm.runTask{try{
            if(deleteGroupInstead)ApiClient.request("group-chats/$id",HttpMethod.Delete)
            else ApiClient.request("group-chats/$id/leave",HttpMethod.Post)
            confirmLeave=false;back()
        }finally{leaving=false}}}},enabled=!leaving){Text(if(leaving){if(deleteGroupInstead)"Deleting..." else "Leaving..."}else{if(deleteGroupInstead)"Delete group" else "Leave group"},color=Color(0xFFFF777E))}}
    )
    openedGallery?.let{SharedGalleryViewer(it,vm){openedGallery=null}}
    openedGroupMedia?.let{media->QuickieViewer(media,dismiss={openedGroupMedia=null},quickie=openedGroupQuickie,onReport={val message=openedGroupMediaMessage;openedGroupMedia=null;if(message!=null&&message.str("senderId")!=me){reportTargetId=message.str("senderId");groupSafetyChoiceOpen=false;groupBlockAfterReport=false;groupReportContentType="CHAT_MESSAGE";groupReportContentId=message.str("id")}})}
    if(groupAttachments)AlertDialog(onDismissRequest={groupAttachments=false},title={Text("Share with group")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        TextButton(onClick={groupAttachments=false;groupUploadQuickie=false;groupMediaPicker.launch("image/*")}){Icon(Icons.Default.PhotoLibrary,null);Text(" Send photo")}
        TextButton(onClick={groupAttachments=false;groupUploadQuickie=false;groupMediaPicker.launch("video/*")}){Icon(Icons.Default.Videocam,null);Text(" Send video")}
        TextButton(onClick={groupAttachments=false;groupUploadQuickie=true;groupMediaPicker.launch("image/*")}){Icon(Icons.Default.LocalFireDepartment,null);Text(" Send photo Quickie")}
        TextButton(onClick={groupAttachments=false;groupUploadQuickie=true;groupMediaPicker.launch("video/*")}){Icon(Icons.Default.LocalFireDepartment,null);Text(" Send video Quickie")}
        TextButton(onClick={groupAttachments=false;groupVaultPicker=true}){Icon(Icons.Default.Collections,null);Text(" Share a Vault")}
    }},confirmButton={TextButton(onClick={groupAttachments=false}){Text("Cancel")}})
    if(groupVaultPicker)PrivateGalleryPicker(vm,{groupVaultPicker=false}){gallery->groupVaultPicker=false;vm.runTask{ApiClient.request("group-chats/$id/share-gallery",HttpMethod.Post,obj("galleryId" to gallery.str("id")));load()}}
}

@Composable private fun GroupMemberEditor(
    vm:AppViewModel,
    groupId:String,
    creatorId:String,
    currentUserId:String?,
    members:JsonArray,
    pending:JsonArray,
    openProfile:(String)->Unit,
    refreshMembers:suspend ()->Unit
){
    val isCreator=currentUserId==creatorId
    var addDialog by remember(groupId){mutableStateOf(false)}
    var candidates by remember(groupId){mutableStateOf<JsonArray?>(null)}
    var selected by remember(groupId){mutableStateOf(setOf<String>())}
    var removeTarget by remember(groupId){mutableStateOf<JsonObject?>(null)}
    var busy by remember(groupId){mutableStateOf(false)}
    val existing=(members+pending).mapNotNull{(it as? JsonObject)?.strOrNull("id")}.toSet()
    val available=candidates?.filter{item->(item as? JsonObject)?.strOrNull("id")?.let{it !in existing}==true}.orEmpty()
    val capacity=(11-members.size-pending.size).coerceAtLeast(0)

    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text("Members (${members.size+pending.size})",Modifier.weight(1f),fontWeight=FontWeight.Bold,color=Color.White)
        if(isCreator)TextButton(onClick={
            vm.runTask{busy=true;try{candidates=ApiClient.request("group-chats/$groupId/eligible").jsonArray;selected=emptySet();addDialog=true}finally{busy=false}}
        },enabled=!busy&&capacity>0){Text(if(busy)"Loading…" else "Add member")}
    }
    if(members.isEmpty()&&pending.isEmpty())Text("No group members found.",color=Muted)
    LazyColumn(Modifier.fillMaxWidth().heightIn(max=230.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
        items(members.size){index->
            val person=members[index].jsonObject
            val personId=person.str("id")
            Row(Modifier.fillMaxWidth().padding(vertical=3.dp),verticalAlignment=Alignment.CenterVertically){
                Row(Modifier.weight(1f).clickable{openProfile(personId)},verticalAlignment=Alignment.CenterVertically){
                    Avatar(person.strOrNull("photo"),Modifier.size(42.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)){
                        Text(person.str("name"),color=Color.White,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(if(personId==creatorId)"Group creator" else "Accepted member",color=Muted,style=MaterialTheme.typography.labelSmall)
                    }
                }
                if(isCreator&&personId!=creatorId)TextButton({removeTarget=person}){Text("Remove",color=Color(0xFFFFB4AB))}
            }
        }
        items(pending.size){index->
            val person=pending[index].jsonObject
            val personId=person.str("id")
            Row(Modifier.fillMaxWidth().padding(vertical=3.dp),verticalAlignment=Alignment.CenterVertically){
                Row(Modifier.weight(1f).clickable{openProfile(personId)},verticalAlignment=Alignment.CenterVertically){
                    Avatar(person.strOrNull("photo"),Modifier.size(42.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)){
                        Text(person.str("name"),color=Color.White,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text("Invitation pending",color=Muted,style=MaterialTheme.typography.labelSmall)
                    }
                }
                if(isCreator)TextButton({removeTarget=person}){Text("Remove",color=Color(0xFFFFB4AB))}
            }
        }
    }

    if(addDialog)AlertDialog(
        onDismissRequest={if(!busy)addDialog=false},
        title={Text("Add group members")},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("Invite mutual matches who allow requests. They must accept before joining.",color=Muted)
                when{
                    candidates==null->Box(Modifier.fillMaxWidth().height(100.dp),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                    available.isEmpty()->Text("No eligible members are available to add.",color=Muted)
                    else->LazyColumn(Modifier.heightIn(max=330.dp)){
                        items(available.size){index->
                            val person=available[index].jsonObject
                            val personId=person.str("id")
                            val checked=personId in selected
                            ListItem(
                                content={Text(person.str("name"),color=Color.White)},
                                leadingContent={Avatar(person.strOrNull("photo"),Modifier.size(42.dp))},
                                trailingContent={Icon(if(checked)Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,null,tint=Lavender)},
                                colors=ListItemDefaults.colors(containerColor=Color.Transparent),
                                modifier=Modifier.clickable{
                                    selected=if(checked)selected-personId else if(selected.size<capacity)selected+personId else selected
                                }
                            )
                        }
                    }
                }
                if(capacity>0)Text("${selected.size}/$capacity available spaces",color=Lavender,style=MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton={TextButton(onClick={
            vm.runTask{
                busy=true
                try{
                    selected.forEach{personId->ApiClient.request("group-chats/$groupId/invite",HttpMethod.Post,obj("userId" to personId))}
                    refreshMembers()
                    addDialog=false
                }finally{busy=false}
            }
        },enabled=selected.isNotEmpty()&&selected.size<=capacity&&!busy){Text(if(busy)"Inviting…" else "Invite ${selected.size}")}},
        dismissButton={TextButton({if(!busy)addDialog=false}){Text("Cancel")}}
    )

    removeTarget?.let{person->
        AlertDialog(
            onDismissRequest={if(!busy)removeTarget=null},
            title={Text("Remove ${person.str("name")}?")},
            text={Text("They will lose access to this group and its messages.")},
            confirmButton={TextButton(onClick={
                vm.runTask{busy=true;try{ApiClient.request("group-chats/$groupId/remove",HttpMethod.Post,obj("userId" to person.str("id")));refreshMembers();removeTarget=null}finally{busy=false}}
            },enabled=!busy){Text("Remove",color=Color(0xFFFF777E))}},
            dismissButton={TextButton({if(!busy)removeTarget=null}){Text("Cancel")}}
        )
    }
}

@Composable fun PremiumScreen(vm:AppViewModel,onClose:(()->Unit)?=null){
    val context=LocalContext.current
    var sub by remember{mutableStateOf<JsonObject?>(null)}
    var plans by remember{mutableStateOf<Map<String,com.android.billingclient.api.ProductDetails.PricingPhase>>(emptyMap())}
    var busy by remember{mutableStateOf(false)}
    var billingError by remember{mutableStateOf<String?>(null)}
    val premium=(sub?.bool("hasPremium")?:((sub?.str("effectiveTier")?:vm.user.value?.str("subscription"))=="PREMIUM"))
    val scope=rememberCoroutineScope()
    lateinit var billingManager:PlayBillingManager
    billingManager=remember {
        PlayBillingManager(context,{ purchases ->
            purchases.filter{it.purchaseState==com.android.billingclient.api.Purchase.PurchaseState.PURCHASED}
                .forEach { purchase ->
                    scope.launch {
                        busy=true
                        try {
                            // The API validates the token with Google and binds it to this signed-in account.
                            ApiClient.request("billing/google/verify",HttpMethod.Post,buildJsonObject { put("purchaseToken",purchase.purchaseToken) })
                            billingManager.acknowledge(purchase){ acknowledged ->
                                if(acknowledged){ scope.launch { sub=ApiClient.request("subscription").jsonObject;vm.refresh();vm.error.value="Google Play membership verified and linked to your account." } }
                                else billingError="Membership was verified, but Google Play did not confirm acknowledgement. Tap Restore purchases or contact support."
                                busy=false
                            }
                        } catch(e:Exception){busy=false;billingError=e.message?:"Unable to verify this Google Play purchase."}
                    }
                }
        }, { billingError=it })
    }
    DisposableEffect(billingManager){onDispose{billingManager.close()}}
    LaunchedEffect(Unit){runCatching{sub=ApiClient.request("subscription").jsonObject;val a=ApiClient.request("billing/google/availability").jsonObject;if(a.bool("configured")&&a.bool("purchasesEnabled")&&!a.bool("hasPremium")){billingManager.connect(a.str("monthlyProductId"),a.str("annualProductId"),a.str("accountId")){plans=it;if(it.size<2)billingError="One or more Premium plans are unavailable in Google Play.";billingManager.restore()}}else if(!a.bool("purchasesEnabled"))billingError="Google Play memberships are not enabled for this account yet."}.onFailure{billingError=it.message}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){
        Header("Premium","Own the night", action = { onClose?.let { close -> IconButton(onClick=close){Icon(Icons.Default.Close,"Close Premium")} } })
        Column(Modifier.padding(18.dp).glassCard()){
            Image(painterResource(R.drawable.premium_gem),"Premium gem",Modifier.size(88.dp),contentScale=ContentScale.Fit)
            Text(if(premium)"YOU'RE PREMIUM" else "PREMIUM",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
            Text(if(premium)"Every Premium feature is unlocked." else "Wider discovery, advanced filters and read receipts.",color=Muted,modifier=Modifier.padding(vertical=10.dp))
            listOf("See more people across a larger radius","Use advanced discovery filters","Know when your messages are read","Support an independent, adults-only community").forEach{Row(Modifier.padding(vertical=6.dp)){Icon(Icons.Default.CheckCircle,null,tint=HotPink);Spacer(Modifier.width(8.dp));Text(it)}}
            Spacer(Modifier.height(18.dp))
            if(!premium){
                listOf(PlayBillingManager.MONTHLY to "Monthly",PlayBillingManager.ANNUAL to "Annual").forEach{(basePlan,label)->
                    val price=plans[basePlan]?.formattedPrice
                    val fallback=if(basePlan==PlayBillingManager.MONTHLY)"R69.99 / month" else "R599.99 / year"
                    NeonButton("$label  ·  ${price?:fallback}",!busy&&price!=null){val activity=context as? Activity;if(activity==null)billingError="Unable to open Google Play checkout." else billingManager.buy(activity,basePlan)}
                    Spacer(Modifier.height(8.dp))
                }
            }else if(sub?.strOrNull("provider")=="demo") {
                TextButton(enabled=!busy,onClick={scope.launch{busy=true;try{ApiClient.request("subscription/demo-downgrade",HttpMethod.Post);sub=ApiClient.request("subscription").jsonObject;vm.refresh();billingError="Demo membership changed to Free."}catch(e:Exception){billingError=e.message?:"Unable to change demo membership."}finally{busy=false}}}){Text("Return to Free")}
                Text("This demo membership has no Google Play charge. Returning to Free takes effect immediately.",color=Muted,style=MaterialTheme.typography.bodySmall)
            }else {
                TextButton(onClick={runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,"https://play.google.com/store/account/subscriptions?package=${context.packageName}".toUri()))}.onFailure{billingError="Unable to open Google Play subscriptions."}}){Text("Cancel subscription and downgrade to Free")}
                Text("Your Premium access stays active until the end of the current paid period. Google Play will then stop renewing your membership.",color=Muted,style=MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick={billingManager.restore()}){Text("Restore purchases")}
            if(busy)CircularProgressIndicator(color=Lavender,modifier=Modifier.size(26.dp))
            billingError?.let{Text(it,color=HotPink,style=MaterialTheme.typography.bodySmall)}
        }
        Text("Membership is billed by Google Play. Prices and renewal details are shown in Google Play checkout. You can cancel anytime from your Google Play subscriptions.",color=Muted,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(horizontal=24.dp,vertical=8.dp))
    }
}




@Composable fun MeScreen(vm:AppViewModel,lockEnabled:Boolean,setLock:(Boolean)->Unit,openPremium:()->Unit){val context=LocalContext.current;fun openLegal(url:String){PublicLinks.open(context,url){vm.error.value="Unable to open this page."}};val u=vm.user.value;val profile=u?.objectOrNull("profile");var supportRequest by remember{mutableStateOf(false)};var supportRequestCategory by remember{mutableStateOf("Account & login")};fun contactSupport(){supportRequestCategory="Account & login";supportRequest=true};val isAdmin=u?.str("role") in setOf("ADMIN","SUPER_ADMIN");val canCustomizeIcon=vm.entitlements.value?.bool("customAppIcons") == true;val identityVerified=u?.str("verification")?.equals("APPROVED",ignoreCase=true)==true;val locationSharing=u?.objectOrNull("preference")?.bool("locationSharing")==true;var locationBusy by remember{mutableStateOf(false)};val locationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){grants->if(grants.values.any{it})vm.runTask{publishCurrentLocation(context);vm.refresh()}else vm.error.value="Location access is required to share your current area."};var ageAssurance by remember{mutableStateOf<JsonObject?>(null)};var ageAssuranceScreen by remember{mutableStateOf(false)};var ageCameraScreen by remember{mutableStateOf(false)};LaunchedEffect(Unit){runCatching{ApiClient.request("liveness/status").jsonObject["ageAssurance"]?.jsonObject}.onSuccess{ageAssurance=it}};var editor by remember{mutableStateOf(false)};var galleries by remember{mutableStateOf(false)};var partners by remember{mutableStateOf(false)};var appIcons by remember{mutableStateOf(false)};var privacy by remember{mutableStateOf(false)};var about by remember{mutableStateOf(false)};var profileViews by remember{mutableStateOf(false)};var safetyCentre by remember{mutableStateOf(false)};var adminPanel by remember{mutableStateOf(false)};var adminCockpit by remember{mutableStateOf(false)};var identityBadge by remember{mutableStateOf(false)};var deletePrompt by remember{mutableStateOf(false)};var deletingAccount by remember{mutableStateOf(false)};var deleteConfirmation by remember{mutableStateOf("")};var selectedProfile by remember{mutableStateOf<String?>(null)};selectedProfile?.let{ProfileScreen(vm,it){selectedProfile=null};return};if(editor){ProfileEditor(vm,{ editor=false; openPremium() }){editor=false};return};if(identityBadge){OptionalIdentityVerificationScreen(vm){identityBadge=false};return};if(profileViews){ProfileViewsScreen(vm,{profileViews=false}){id->profileViews=false;selectedProfile=id};return};if(safetyCentre){SafetyCentreScreen(vm){safetyCentre=false};return};if(adminPanel&&isAdmin){AdminReviewScreen(vm){adminPanel=false};return};if(adminCockpit&&isAdmin){AdminCockpitScreen(vm){adminCockpit=false};return};if(ageAssuranceScreen){AgeAssuranceScreen(vm,ageAssurance,{ageAssuranceScreen=false},{ageAssuranceScreen=false;ageCameraScreen=true}){ageAssuranceScreen=false;identityBadge=true};return};if(galleries){SharedGalleries(vm){galleries=false};return};if(partners){LinkedPartners(vm,{partners=false}){id->partners=false;selectedProfile=id};return};if(appIcons){AppIconPicker(canCustomizeIcon){appIcons=false};return};if(privacy){PrivacySettings(vm, dismiss={privacy=false});return};if(about){AboutAftrhrsSheet(onDismiss={about=false},onContactSupport={about=false;contactSupport()});return};Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    Header("Me", "Your profile and privacy")
    Column(Modifier.padding(horizontal = 18.dp).glassCard()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(
                u?.array("photos")?.firstOrNull()?.let { it as? JsonObject }?.strOrNull("url"),
                Modifier.size(82.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    profile?.str("displayName")?.takeIf { it.isNotBlank() } ?: "AFTRHRS member",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(u?.str("email").orEmpty(), color = Muted)
                Text(u?.str("verification").orEmpty(), color = Lavender)
            }
        }
    }
    Column(Modifier.padding(horizontal = 18.dp).glassCard()) {
        SettingsItem(Icons.Default.Edit, "Edit profile", "Photos, bio, identity and interests") { editor = true }
        SettingsItem(Icons.Default.Diamond, "AFTRHRS Premium", "Explore membership features and benefits") { openPremium() }
        if (isAdmin) {
            Text("Admin Menu", Modifier.padding(start = 16.dp, top = 18.dp), color = Lavender, fontWeight = FontWeight.Bold)
            SettingsItem(Icons.Default.VerifiedUser, "Admin Review", "Review profile photos and identity submissions") { adminPanel = true }; SettingsItem(Icons.Default.Campaign, "System Messages & Members", "Send targeted messages and manage Premium gifts") { adminCockpit = true }
        }

        Text("My Settings", Modifier.padding(start = 16.dp, top = 18.dp), color = Lavender, fontWeight = FontWeight.Bold)
        SettingsItem(
            if (locationSharing) Icons.Default.LocationOn else Icons.Default.LocationOff,
            if (locationSharing) "Location sharing is on" else "Share current area",
            if (locationSharing) "Nearby discovery · city display is optional · tap to stop" else "Off · tap to enable"
        ) {
            if (!locationBusy) {
                locationBusy = true
                vm.runTask {
                    try {
                        if (locationSharing) {
                            ApiClient.request("location/disable", HttpMethod.Post)
                            vm.refresh()
                        } else if (
                            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        ) {
                            publishCurrentLocation(context)
                            vm.refresh()
                        } else {
                            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                        }
                    } finally {
                        locationBusy = false
                    }
                }
            }
        }
        SettingsItem(Icons.Default.Security, "My Privacy & Safety", "Visibility, requests, receipts and discovery") { privacy = true }
        SettingsItem(Icons.Default.Face, "App Lock", if (lockEnabled) "On" else "Off") { setLock(!lockEnabled) }
        SettingsItem(Icons.Default.Apps, "Discreet App Icon", if (canCustomizeIcon) "Choose your home-screen icon" else "Premium feature") { appIcons = true }
        SettingsItem(Icons.Default.Link, "Linked Partners", "Invite, confirm and manage partners") { partners = true }
        SettingsItem(Icons.Default.Collections, "My Vaults", "Manage your photo vaults and shared access") { galleries = true }
        SettingsItem(Icons.Default.VisibilityOff, "Sensitive chat media", "Choose what chat photos and videos you can view") {
            vm.runTask {
                val link = ApiClient.request("media-consent/link", HttpMethod.Post).jsonObject.str("url")
                PublicLinks.open(context, link) { vm.error.value = "Unable to open the AFTRHRS website." }
            }
        }
        if (!identityVerified) {
            SettingsItem(
                Icons.Default.VerifiedUser,
                "Optional ID verification",
                if (u?.str("verification") in setOf("PENDING", "REVIEW")) "Your submission is under review" else "Request the verified badge"
            ) { identityBadge = true }
        }
        SettingsItem(
            Icons.Default.Visibility,
            "Profile views",
            if (u?.str("subscription") == "PREMIUM") "See visitors from the last 7 days" else "See your 4 most recent visitors"
        ) { profileViews = true }

        Text("Safety & Support", Modifier.padding(start = 16.dp, top = 18.dp), color = Lavender, fontWeight = FontWeight.Bold)
        SettingsItem(Icons.Default.HealthAndSafety, "Safety Centre", "Reporting, moderation, child safety and safer connections") { safetyCentre = true }
        SettingsItem(Icons.Default.HealthAndSafety, "Child Safety Standards", "Our commitment to protecting children") { openLegal(PublicLinks.CHILD_SAFETY_STANDARDS) }
        SettingsItem(Icons.Default.Report, "Report a Child Safety Concern", "Report suspected underage use, exploitation or abuse") { supportRequestCategory="Child safety concern";supportRequest=true }
        SettingsItem(Icons.Default.Groups, "Community Guidelines", "How members can keep AFTRHRS safe") { openLegal(PublicLinks.COMMUNITY_GUIDELINES) }
        SettingsItem(Icons.Default.PanTool, "Privacy Policy", "How we protect your data") { openLegal(PublicLinks.PRIVACY) }
        SettingsItem(Icons.Default.Description, "End User Licence Agreement", "Read the AFTRHRS EULA") { openLegal(PublicLinks.TERMS) }
        SettingsItem(Icons.Default.SupportAgent, "Contact Support", "Send a message to the AFTRHRS team") { contactSupport() }
        if (ageAssurance != null && ageAssurance?.strOrNull("status") != "PASSED" &&
            (ageAssurance?.bool("enabled") == true || ageAssurance?.strOrNull("status") != "NOT_STARTED")
        ) {
            SettingsItem(
                Icons.Default.Badge,
                "Age assurance",
                if (ageAssurance?.strOrNull("status") == "PENDING") "Your age check is processing" else "Review age check status and next steps"
            ) { ageAssuranceScreen = true }
        }
        SettingsItem(Icons.Default.Info, "About AFTRHRS", "Policies, app version and build") { about = true }
    }
    SettingsItem(Icons.Default.PersonOff, "Delete account", "Permanently close your AFTRHRS account") { deletePrompt = true }
    SettingsItem(Icons.AutoMirrored.Filled.Logout, "Sign out", null) { vm.logout() }
    Spacer(Modifier.height(24.dp))
}
    if(supportRequest)SupportRequestDialog(vm,initialCategory=supportRequestCategory){supportRequest=false}
    if(deletePrompt)AlertDialog(

    onDismissRequest={if(!deletingAccount)deletePrompt=false},
    title={Text("Delete your AFTRHRS account?")},
    text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text("This closes your account, hides your profile, cancels your AFTRHRS membership and removes your identity verification evidence. Some information may be retained under the Privacy Policy for legal and safety purposes.")
        Text("Deleting your account does not automatically cancel a subscription billed by Google Play. Manage any Play subscription separately.")
        Text("Type DELETE to confirm.",fontWeight=FontWeight.Bold)
        OutlinedTextField(deleteConfirmation,{deleteConfirmation=it},label={Text("Confirmation")},singleLine=true,modifier=Modifier.fillMaxWidth())
    }},
    dismissButton={TextButton(onClick={deletePrompt=false;deleteConfirmation=""},enabled=!deletingAccount){Text("Keep account")}},
    confirmButton={ElectricButton(onClick={
        deletingAccount=true
        vm.runTask {
            try {
                ApiClient.request("account/delete",HttpMethod.Post)
                deletePrompt=false
                deleteConfirmation=""
                vm.logout()
            } finally { deletingAccount=false }
        }
    },enabled=!deletingAccount&&deleteConfirmation=="DELETE"){Text(if(deletingAccount)"Deleting…" else "Delete account")}}
)}

@Composable fun SupportRequestDialog(vm:AppViewModel,contactEmailRequired:Boolean=false,initialCategory:String="Account & login",dismiss:()->Unit){
    val context=LocalContext.current
    val categories=listOf("Account & login","Billing","Technical issue","Child safety concern","Other")
    var category by remember(initialCategory){mutableStateOf(initialCategory)}
    var contactEmail by remember{mutableStateOf("")}
    var subject by remember{mutableStateOf("")}
    var message by remember{mutableStateOf("")}
    var menuOpen by remember{mutableStateOf(false)}
    var sending by remember{mutableStateOf(false)}
    var sent by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    if(sent){
        AlertDialog(onDismissRequest=dismiss,title={Text("Request sent")},text={Text(if(contactEmailRequired)"Your message has been sent to AFTRHRS Support. We’ll reply to the email address you provided." else "Your message has been sent to AFTRHRS Support. We’ll reply to the email address on your account.")},confirmButton={TextButton(onClick=dismiss){Text("Done")}})
    }else AlertDialog(
        onDismissRequest={if(!sending)dismiss()},
        title={Text("Contact Support")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(if(contactEmailRequired)"Send us a message without leaving AFTRHRS. Add an email address where we can reach you." else "Send us a message without leaving AFTRHRS. Your account and app details will be included so we can follow up.",color=Muted,style=MaterialTheme.typography.bodySmall)
            if(contactEmailRequired)OutlinedTextField(contactEmail,{contactEmail=it.take(254);error=null},label={Text("Email address")},singleLine=true,enabled=!sending,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),modifier=Modifier.fillMaxWidth())
            Box {
                OutlinedButton(onClick={menuOpen=true},modifier=Modifier.fillMaxWidth(),enabled=!sending){Text(category,modifier=Modifier.weight(1f));Icon(Icons.Default.ArrowDropDown,null)}
                DropdownMenu(expanded=menuOpen,onDismissRequest={menuOpen=false}){categories.forEach{option->DropdownMenuItem(text={Text(option)},onClick={category=option;menuOpen=false})}}
            }
            OutlinedTextField(value=subject,onValueChange={subject=it.take(120)},label={Text("Subject")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!sending)
            OutlinedTextField(value=message,onValueChange={message=it.take(5000)},label={Text("How can we help?")},minLines=4,maxLines=7,modifier=Modifier.fillMaxWidth(),enabled=!sending)
            error?.let{Text(it,color=HotPink,style=MaterialTheme.typography.bodySmall)}
        }},
        dismissButton={TextButton(onClick=dismiss,enabled=!sending){Text("Cancel")}},
        confirmButton={TextButton(enabled=!sending&&subject.trim().length>=3&&message.trim().length>=10&&(!contactEmailRequired||android.util.Patterns.EMAIL_ADDRESS.matcher(contactEmail.trim()).matches()),onClick={
            sending=true;error=null
            vm.runTask {
                try {
                    val info=context.packageManager.getPackageInfo(context.packageName,0)
                    val version=info.versionName?:"Unknown"
                    val build=androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info).toString()
                    ApiClient.request("support/request",HttpMethod.Post,obj("category" to category,"subject" to subject.trim(),"message" to message.trim(),"email" to if(contactEmailRequired)contactEmail.trim() else null,"deviceType" to "${Build.MANUFACTURER} ${Build.MODEL}","appVersion" to version,"appBuild" to build))
                    sent=true
                }catch(e:Exception){error=e.message?:"Your support request could not be sent. Please try again shortly."}
                finally{sending=false}
            }
        }){Text(if(sending)"Sending…" else "Send request")}}
    )
}

private fun profileViewTime(value:String?):String?=value?.let{runCatching{DateUtils.getRelativeTimeSpanString(Instant.parse(it).toEpochMilli(),System.currentTimeMillis(),DateUtils.MINUTE_IN_MILLIS).toString()}.getOrNull()}

@Composable private fun AgeAssuranceScreen(vm:AppViewModel,initial:JsonObject?,dismiss:()->Unit,startAgeCheck:()->Unit,submitId:()->Unit){
    var status by remember{mutableStateOf(initial)}
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    fun refresh(){vm.runTask{loading=true;error=null;try{status=ApiClient.request("liveness/status").jsonObject["ageAssurance"]?.jsonObject}catch(e:Exception){error=e.message?:"Age assurance status could not be loaded."}finally{loading=false}}}
    LaunchedEffect(Unit){refresh()}
    val ageStatus=status?.strOrNull("status")?:"NOT_STARTED"
    val verification=vm.user.value?.strOrNull("verification")
    val idReviewInProgress=verification in setOf("PENDING","REVIEW")
    BackHandler(onBack=dismiss)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        Header("Age assurance","Review your age-check status") { IconButton(dismiss){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")} }
        Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(when(ageStatus){"PASSED"->"Age check passed";"ADDITIONAL_VERIFICATION_REQUIRED"->"Complete an age check";"REVIEW_REQUIRED"->"Age check needs review";"PENDING"->"Age check processing";else->"Age assurance required"},style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=Color.White)
            Text(when(ageStatus){"PASSED"->"Your age-assurance check is complete. Automated age estimation is probabilistic and does not verify your identity.";"ADDITIONAL_VERIFICATION_REQUIRED"->"The automated estimate needs additional review. This does not mean you are under 18. Submit your ID for staff review.";"REVIEW_REQUIRED"->"This result needs staff review. Submit your ID so the team can confirm you meet the 18+ requirement.";"PENDING"->"Your age check is still processing. Refresh its status or submit ID for staff review.";else->"Complete the available age-assurance step. AFTRHRS is for people aged 18 and over."},color=Muted)
            Text("Automated age estimation is probabilistic; it does not prove your age. An approved ID review resolves age assurance and separately grants the Verified Badge.",color=Muted,style=MaterialTheme.typography.bodySmall)
        }
        if(status?.bool("enabled")==true&&ageStatus in setOf("NOT_STARTED","PENDING"))ElectricButton(startAgeCheck,Modifier.fillMaxWidth()){Text(if(ageStatus=="PENDING")"Resume age check" else "Start age check")}
        if(ageStatus!="PASSED"&&!idReviewInProgress)ElectricButton(submitId,Modifier.fillMaxWidth()){Text("Submit ID for review")}
        if(idReviewInProgress)Text("Your ID submission is already with the review team. Refresh this screen after the review is complete.",color=Muted)
        OutlinedButton(onClick={refresh()},modifier=Modifier.fillMaxWidth(),enabled=!loading){if(loading)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)else Icon(Icons.Default.Refresh,null);Spacer(Modifier.width(8.dp));Text(if(loading)"Refreshing…" else "Refresh status")}
        error?.let{Text(it,color=Color(0xFFFF6677))}
        if(status?.bool("required")==false)Text("This check is not currently blocking your account.",color=Muted,style=MaterialTheme.typography.bodySmall)
    }
}

@Composable private fun ProfileViewsScreen(vm:AppViewModel,dismiss:()->Unit,openProfile:(String)->Unit){
    var response by remember{mutableStateOf<JsonObject?>(null)}
    var loading by remember{mutableStateOf(true)}
    fun load(){vm.runTask{loading=true;try{response=ApiClient.request("profile-views").jsonObject}finally{loading=false}}}
    LaunchedEffect(Unit){load()}
    val premium=response?.bool("premium")==true
    val visitors=(response?.array("visitors")?:JsonArray(emptyList())).map{it.jsonObject}.let{if(premium)it else it.take(4)}
    BackHandler(onBack=dismiss)
    Column(Modifier.fillMaxSize()){
        Header("Profile views",if(premium)"Visitors from the last 7 days, newest first." else "Your 4 most recent profile views, newest first."){IconButton(dismiss){Icon(Icons.Default.Close,"Back")}}
        when{
            loading->Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator(color=Electric)}
            visitors.isEmpty()->Box(Modifier.fillMaxSize().padding(28.dp),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){Icon(Icons.Default.VisibilityOff,null,tint=Muted,modifier=Modifier.size(56.dp));Text("No profile views yet",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("When someone visits your profile, they'll appear here.",color=Muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}}
            else->LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(horizontal=14.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                items(visitors.chunked(2)){row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){row.forEach{visitor->val anonymous=visitor.bool("anonymous")||visitor.strOrNull("id")==null;Column(Modifier.weight(1f).glassCard(10).then(if(anonymous)Modifier else Modifier.clickable{visitor.strOrNull("id")?.let(openProfile)}),verticalArrangement=Arrangement.spacedBy(8.dp)){Box{Avatar(visitor.strOrNull("photo"),Modifier.fillMaxWidth().aspectRatio(1f));Icon(Icons.Default.Visibility,null,tint=Color.White,modifier=Modifier.align(Alignment.TopEnd).padding(7.dp).size(18.dp))};Text(visitor.strOrNull("name")?:"Private visitor",fontWeight=FontWeight.Bold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis);Text(profileViewTime(visitor.strOrNull("viewedAt"))?:"Identity hidden",color=Muted,style=MaterialTheme.typography.bodySmall)}};if(row.size==1)Spacer(Modifier.weight(1f))}}
                if(!premium)item{Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(7.dp)){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){Icon(Icons.Default.AutoAwesome,null,tint=Lavender);Text("Premium remembers more",fontWeight=FontWeight.Bold,color=Lavender)};Text("Upgrade to see profile visitors from the full last 7 days. Visits made using Private Browsing remain anonymous.",color=Muted)}}
                item{Spacer(Modifier.height(18.dp))}
            }
        }
    }
}

@Composable private fun AdminReviewScreen(vm:AppViewModel,dismiss:()->Unit){
    var tab by remember{mutableIntStateOf(0)}
    var photos by remember{mutableStateOf(JsonArray(emptyList()))}
    var identities by remember{mutableStateOf<List<JsonObject>>(emptyList())}
    var loading by remember{mutableStateOf(true)}
    var reviewPhoto by remember{mutableStateOf<JsonObject?>(null)}
    var reviewIdentity by remember{mutableStateOf<JsonObject?>(null)}
    var reviewBusy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf<String?>(null)}
    fun load(){vm.runTask{loading=true;try{photos=ApiClient.request("admin/profile-photos").jsonArray;identities=ApiClient.request("admin/users").jsonArray.map{it.jsonObject}.filter{it.objectOrNull("verification")?.str("status") in setOf("PENDING","REVIEW")}}finally{loading=false}}}
    LaunchedEffect(Unit){load()}
    BackHandler(onBack=dismiss)
    Column(Modifier.fillMaxSize()){
        Header("Admin reviews","Role-protected moderation queues"){IconButton(dismiss){Icon(Icons.Default.Close,"Back")}}
        PrimaryTabRow(tab){Tab(tab==0,{tab=0},text={Text("Photos (${photos.size})")});Tab(tab==1,{tab=1},text={Text("Identity (${identities.size})")})}
        PullToRefreshBox(loading,{load()},Modifier.weight(1f)){
            if(loading&&photos.isEmpty()&&identities.isEmpty())Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator(color=Electric)}
            else if(tab==0)AdminPhotoQueue(photos,select={reviewPhoto=it})
            else AdminIdentityQueue(identities,select={reviewIdentity=it})
        }
    }
    reviewPhoto?.let{photo->PhotoReviewDialog(photo,reviewBusy,{reviewPhoto=null}){status,note->reviewBusy=true;vm.runTask{try{ApiClient.request("admin/profile-photos/${photo.str("id")}",HttpMethod.Patch,buildJsonObject{put("status",status);put("note",note)});reviewPhoto=null;message="Profile photo ${status.lowercase()}.";load()}finally{reviewBusy=false}}}}
    reviewIdentity?.let{member->IdentityReviewDialog(member,reviewBusy,{reviewIdentity=null}){status,note->reviewBusy=true;vm.runTask{try{ApiClient.request("admin/users/${member.str("id")}/verification",HttpMethod.Patch,buildJsonObject{put("status",status);put("note",note)});reviewIdentity=null;message="Identity submission ${status.lowercase()}.";load()}finally{reviewBusy=false}}}}
    message?.let{AlertDialog(onDismissRequest={message=null},confirmButton={TextButton({message=null}){Text("OK")}},title={Text("Admin review")},text={Text(it)})}
}

@Composable private fun AdminPhotoQueue(photos:JsonArray,select:(JsonObject)->Unit){LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){if(photos.isEmpty())item{AdminEmptyState(Icons.Default.PhotoLibrary,"No profile photos are waiting for review.")};items(photos.size){index->val photo=photos[index].jsonObject;val user=photo.objectOrNull("user");Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(10.dp)){ProtectedMediaImage(authenticatedImageModel(photo.strOrNull("url")),"Pending profile photo",Modifier.fillMaxWidth().heightIn(min=220.dp,max=430.dp).clip(RoundedCornerShape(18.dp)).clickable{select(photo)},contentScale=ContentScale.Crop);Text(user?.objectOrNull("profile")?.strOrNull("displayName")?:user?.strOrNull("email")?:"Member",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium);profileViewTime(photo.strOrNull("createdAt"))?.let{Text("Submitted $it",color=Muted)};ElectricButton({select(photo)},Modifier.fillMaxWidth()){Text("Review photo")}}}}}

@Composable private fun AdminIdentityQueue(members:List<JsonObject>,select:(JsonObject)->Unit){LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){if(members.isEmpty())item{AdminEmptyState(Icons.Default.Badge,"No identity submissions are waiting for review.")};items(members.size){index->val member=members[index];val verification=member.objectOrNull("verification");val evidence=member.objectOrNull("_count")?.int("verificationEvidence")?:0;Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(6.dp)){Text(member.objectOrNull("profile")?.strOrNull("displayName")?:member.strOrNull("email")?:"Member",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium);member.strOrNull("email")?.let{Text(it,color=Muted)};Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){AssistChip({},label={Text(verification?.str("status")?:"PENDING")});AssistChip({},label={Text("$evidence / 3 images")})};profileViewTime(verification?.strOrNull("submittedAt"))?.let{Text("Submitted $it",color=Muted,style=MaterialTheme.typography.bodySmall)};ElectricButton({select(member)},Modifier.fillMaxWidth(),enabled=evidence==3){Text(if(evidence==3)"Review identity" else "Waiting for all evidence")}}}}}

@Composable private fun AdminEmptyState(icon:androidx.compose.ui.graphics.vector.ImageVector,text:String){Box(Modifier.fillMaxWidth().padding(vertical=70.dp),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){Icon(icon,null,tint=Muted,modifier=Modifier.size(58.dp));Text(text,color=Muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}}}

@Composable private fun PhotoReviewDialog(photo:JsonObject,busy:Boolean,dismiss:()->Unit,decide:(String,String)->Unit){var note by remember(photo){mutableStateOf("")};AlertDialog(onDismissRequest={if(!busy)dismiss()},title={Text("Profile photo review")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){ProtectedMediaImage(authenticatedImageModel(photo.strOrNull("url")),"Profile photo awaiting moderation",Modifier.fillMaxWidth().heightIn(min=280.dp,max=470.dp).clip(RoundedCornerShape(16.dp)),contentScale=ContentScale.Fit);OutlinedTextField(note,{note=it.take(500)},label={Text("Reason if rejecting")},minLines=3,modifier=Modifier.fillMaxWidth())}},dismissButton={OutlinedButton({decide("REJECTED",note.trim())},enabled=!busy&&note.isNotBlank()){Text("Reject")}},confirmButton={ElectricButton({decide("APPROVED",note.trim())},enabled=!busy){Text(if(busy)"Saving…" else "Approve")}})}

@Composable private fun IdentityReviewDialog(member:JsonObject,busy:Boolean,dismiss:()->Unit,decide:(String,String)->Unit){
    var note by remember(member){mutableStateOf("")}
    val id=member.str("id")
    AlertDialog(
        onDismissRequest={if(!busy)dismiss()},
        title={Text("Identity review")},
        text={Column(Modifier.heightIn(max=610.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Text(member.objectOrNull("profile")?.strOrNull("displayName")?:member.strOrNull("email")?:"Member",fontWeight=FontWeight.Bold)
            listOf("id-front" to "ID front","id-back" to "ID back","selfie-with-id" to "Selfie holding ID").forEach{(slug,label)->
                Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
                    ProtectedMediaImage(authenticatedImageModel("/api/v1/admin/verifications/$id/evidence/$slug"),label,Modifier.fillMaxWidth().heightIn(min=190.dp,max=360.dp).clip(RoundedCornerShape(14.dp)),contentScale=ContentScale.Fit)
                    Text(label,color=Lavender,fontWeight=FontWeight.SemiBold)
                }
            }
            Text("Confirm age and identity from the original evidence before deciding.",color=Muted,style=MaterialTheme.typography.bodySmall)
            OutlinedTextField(note,{note=it.take(500)},label={Text("Reviewer note / rejection reason")},minLines=3,modifier=Modifier.fillMaxWidth())
        }},
        dismissButton={OutlinedButton({decide("REJECTED",note.trim())},enabled=!busy&&note.isNotBlank()){Text("Reject")}},
        confirmButton={ElectricButton({decide("APPROVED",note.trim())},enabled=!busy){Text(if(busy)"Saving…" else "Approve")}}
    )
}
@Composable private fun SettingsItem(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,subtitle:String?,action:()->Unit){ListItem(content={Text(title,fontWeight=FontWeight.SemiBold)},supportingContent={subtitle?.let{Text(it)}},leadingContent={Icon(icon,null,tint=Lavender)},trailingContent={Icon(Icons.Default.ChevronRight,null)},colors=ListItemDefaults.colors(containerColor=Color.Transparent),modifier=Modifier.padding(horizontal=10.dp).clickable(onClick=action))}

private data class LauncherIconChoice(val id:String,val title:String,val component:String,val resource:Int)
@Composable private fun AppIconPicker(isPremium:Boolean,dismiss:()->Unit){val context=LocalContext.current;val choices=listOf(LauncherIconChoice("default","AFTRDRK","DefaultIcon",R.drawable.app_icon_default),LauncherIconChoice("eclipse","Eclipse","EclipseIcon",R.drawable.app_icon_eclipse),LauncherIconChoice("midnight","Midnight","MidnightIcon",R.drawable.app_icon_midnight),LauncherIconChoice("aurora","Aurora","AuroraIcon",R.drawable.app_icon_aurora),LauncherIconChoice("prism","Prism","PrismIcon",R.drawable.app_icon_prism),LauncherIconChoice("orbit","Orbit","OrbitIcon",R.drawable.app_icon_orbit));val preferences=remember{context.getSharedPreferences("launcher_icon",Context.MODE_PRIVATE)};var selected by remember{mutableStateOf(preferences.getString("selected","default")?:"default")};fun select(choice:LauncherIconChoice){if(!isPremium)return;val manager=context.packageManager;val packageName=context.packageName;val selectedComponent=ComponentName(packageName,"$packageName.launcher.${choice.component}");manager.setComponentEnabledSetting(selectedComponent,PackageManager.COMPONENT_ENABLED_STATE_ENABLED,PackageManager.DONT_KILL_APP);choices.filter{it.id!=choice.id}.forEach{other->manager.setComponentEnabledSetting(ComponentName(packageName,"$packageName.launcher.${other.component}"),PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP)};preferences.edit { putString("selected",choice.id) };selected=choice.id};BackHandler(onBack=dismiss);Column(Modifier.fillMaxSize().padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){Header("App icon","Choose a discreet look for AFTRHRS"){IconButton(dismiss){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")}};if(!isPremium){Box(Modifier.fillMaxWidth().padding(vertical=54.dp),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){Icon(Icons.Default.Apps,null,tint=Lavender,modifier=Modifier.size(56.dp));Text("Premium icon styles",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("Upgrade to Premium to choose from five discreet AFTRHRS icons.",color=Muted,textAlign=androidx.compose.ui.text.style.TextAlign.Center)}}}else{Text("Some launchers may take a few moments to refresh.",color=Muted);LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(12.dp)){items(choices.chunked(2)){row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){row.forEach{choice->Column(Modifier.weight(1f).glassCard(12).clickable{select(choice)},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){Image(painterResource(choice.resource),choice.title,Modifier.size(112.dp).clip(RoundedCornerShape(24.dp)),contentScale=ContentScale.Crop);Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){Text(choice.title,fontWeight=FontWeight.SemiBold,color=Color.White);if(selected==choice.id)Icon(Icons.Default.CheckCircle,"Selected",tint=Lavender,modifier=Modifier.size(18.dp))}}};if(row.size==1)Spacer(Modifier.weight(1f))}}}};OutlinedButton(dismiss,Modifier.fillMaxWidth()){Text("Done")};Spacer(Modifier.height(24.dp))}}

@Composable private fun LinkedPartners(vm:AppViewModel,dismiss:()->Unit,openProfile:(String)->Unit){var links by remember{mutableStateOf<JsonArray?>(null)};var email by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};fun load(){vm.runTask{links=ApiClient.request("partners").jsonArray}};fun remove(link:JsonObject){vm.runTask{ApiClient.request("partners/${link.str("id")}",HttpMethod.Delete);links=ApiClient.request("partners").jsonArray}};fun respond(link:JsonObject,accept:Boolean){vm.runTask{ApiClient.request("partners/${link.str("id")}/respond",HttpMethod.Post,obj("accept" to accept));links=ApiClient.request("partners").jsonArray}};LaunchedEffect(Unit){load()};BackHandler(onBack=dismiss);Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){Header("Linked partners","Invite and manage partner connections"){IconButton(dismiss){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")}};Text("Invite a partner using the email address registered to their AFTRHRS account. The connection appears publicly only after they accept.",color=Muted,style=MaterialTheme.typography.bodySmall);OutlinedTextField(email,{email=it.trimStart()},label={Text("Partner's registered email")},singleLine=true,modifier=Modifier.fillMaxWidth());ElectricButton(onClick={busy=true;vm.runTask{try{ApiClient.request("partners",HttpMethod.Post,obj("email" to email.trim()));email="";links=ApiClient.request("partners").jsonArray;vm.error.value="Partner invitation submitted."}finally{busy=false}}},enabled=email.contains('@')&&!busy){if(busy)CircularProgressIndicator(Modifier.size(20.dp),color=Color.White,strokeWidth=2.dp)else{Icon(Icons.Default.PersonAdd,null);Text(" Send invitation")}};Text("Connections",color=Lavender,fontWeight=FontWeight.Bold);val current=links;if(current==null)Box(Modifier.fillMaxWidth().padding(30.dp),contentAlignment=Alignment.Center){CircularProgressIndicator()}else if(current.isEmpty())Text("No linked partners or invitations yet.",color=Muted,modifier=Modifier.padding(vertical=24.dp))else LazyColumn(Modifier.heightIn(max=390.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){items(current.size){index->val link=current[index].jsonObject;val partner=link.objectOrNull("partner");val status=link.str("status");val incoming=link.bool("incoming");Column(Modifier.fillMaxWidth().glassCard()){Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(50.dp).background(Electric.copy(alpha=.18f),CircleShape),contentAlignment=Alignment.Center){Text(partner?.str("displayName")?.firstOrNull()?.uppercaseChar()?.toString()?:"?",color=Lavender,fontWeight=FontWeight.Bold)};Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text(partner?.str("displayName")?:"Member",fontWeight=FontWeight.Bold,color=Color.White);Text(when{status=="ACCEPTED"->"Confirmed partner";status=="PENDING"&&incoming->"Invited you";status=="PENDING"->"Invitation pending";else->"Declined"},color=Muted,style=MaterialTheme.typography.bodySmall)};if(status=="ACCEPTED")IconButton({partner?.strOrNull("id")?.let(openProfile)}){Icon(Icons.Default.ChevronRight,"Open profile",tint=Lavender)}};if(status=="PENDING"&&incoming)Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){ElectricButton({respond(link,true)},Modifier.weight(1f)){Text("Accept")};OutlinedButton({respond(link,false)},Modifier.weight(1f)){Text("Decline")}}else TextButton({remove(link)},Modifier.align(Alignment.End)){Text(if(status=="ACCEPTED")"Unlink" else "Remove",color=Color(0xFFFFB4AB))}}}};OutlinedButton(dismiss,Modifier.fillMaxWidth()){Text("Done")};Spacer(Modifier.height(24.dp))}}

@Composable private fun PrivacyToggle(title:String,checked:Boolean,enabled:Boolean=true,onChecked:(Boolean)->Unit){Row(Modifier.fillMaxWidth().padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){Text(title,color=if(enabled)Color.White else Muted,modifier=Modifier.weight(1f));Switch(checked,onChecked,enabled=enabled)}}
@Composable private fun PrivacySection(title:String,content:@Composable ColumnScope.()->Unit){Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(2.dp)){Text(title,color=Lavender,fontWeight=FontWeight.Bold,modifier=Modifier.padding(bottom=3.dp));content()}}
@Composable private fun PrivacySettings(vm:AppViewModel,initiallyExpandBlocked:Boolean=false,dismiss:()->Unit){
    val context=LocalContext.current
    val user=vm.user.value
    val preference=user?.objectOrNull("preference")
    val locationSharing=preference?.bool("locationSharing")==true
    var canBrowsePrivately by remember { mutableStateOf(false) }
    LaunchedEffect(vm.entitlements.value) {
        canBrowsePrivately = vm.entitlements.value?.bool("privateProfileViewing") == true
    }
    fun initial(key:String,default:Boolean)=preference?.get(key)?.jsonPrimitive?.booleanOrNull?:default
    var showAge by remember{mutableStateOf(initial("showAge",true))};var showPosition by remember{mutableStateOf(initial("showPosition",true))};var hideOnline by remember{mutableStateOf(initial("hideOnline",false))};var hideDistance by remember{mutableStateOf(initial("hideDistance",false))};var showCity by remember{mutableStateOf(initial("showCity",false))};var pauseDiscovery by remember{mutableStateOf(initial("pauseDiscovery",false))};var browsePrivately by remember{mutableStateOf(initial("browsePrivately",false))};var markChatted by remember{mutableStateOf(initial("markChattedOnGrid",true))};var showUnread by remember{mutableStateOf(initial("showGridMessageCount",true))};var allowMessages by remember{mutableStateOf(initial("allowMessages",true))};var allowRequests by remember{mutableStateOf(initial("allowRequests",true))};var readReceipts by remember{mutableStateOf(initial("allowReadReceipts",true))};var notifications by remember{mutableStateOf(initial("notifications",true))};var crushAlerts by remember{mutableStateOf(initial("crushAlerts",true))};var preview by remember{mutableStateOf(preference?.strOrNull("notificationPreview")?:"PRIVATE")};var saving by remember{mutableStateOf(false)}
    val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){}
    BackHandler(onBack=dismiss);Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){Header("Privacy & safety","Manage your privacy and member safety"){IconButton(dismiss){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")}};
        PrivacySection("Visibility"){PrivacyToggle("Show my age",showAge){showAge=it};PrivacyToggle("Show my position",showPosition){showPosition=it};PrivacyToggle("Hide online status",hideOnline){hideOnline=it};PrivacyToggle("Hide my distance",hideDistance){hideDistance=it};PrivacyToggle("Show my city",showCity,locationSharing){showCity=it};Text("When enabled, your geocoded city appears on your profile. Your exact coordinates remain private. City-based event promotions would require a separate opt-in.",color=Muted,style=MaterialTheme.typography.bodySmall);PrivacyToggle("Pause discovery",pauseDiscovery){pauseDiscovery=it};PrivacyToggle("Browse privately",browsePrivately,canBrowsePrivately){browsePrivately=it};if(!canBrowsePrivately)Text("Private browsing requires Premium.",color=Muted,style=MaterialTheme.typography.bodySmall)}
        PrivacySection("The Grid"){PrivacyToggle("Mark profiles I've chatted with",markChatted){markChatted=it};PrivacyToggle("Show unread message counts",showUnread){showUnread=it};Text("These indicators are only visible to you.",color=Muted,style=MaterialTheme.typography.bodySmall)}
        PrivacySection("Connections"){PrivacyToggle("Allow messages from other users",allowMessages){allowMessages=it;if(!it)allowRequests=false};Text("When off, other members cannot send you direct messages, even in existing chats. Group chats are unaffected.",color=Muted,style=MaterialTheme.typography.bodySmall);PrivacyToggle("Allow message requests",allowRequests,allowMessages){allowRequests=it};PrivacyToggle("Share read receipts",readReceipts){readReceipts=it}}

        PrivacySection("Notifications"){PrivacyToggle("Allow notifications",notifications){notifications=it;if(it&&Build.VERSION.SDK_INT>=33)notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)};PrivacyToggle("Enable Crush Alerts",crushAlerts){crushAlerts=it};Text("Get an alert when a mutual like is online and ready to chat.",color=Muted,style=MaterialTheme.typography.bodySmall);Text("Notification previews",color=if(notifications)Color.White else Muted,modifier=Modifier.padding(top=5.dp));Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(preview=="PRIVATE",{preview="PRIVATE"},label={Text("Private")},enabled=notifications);FilterChip(preview=="FULL",{preview="FULL"},label={Text("Full")},enabled=notifications)}}

        PrivacySection("Blocked members"){BlockedMembersManager(vm,initiallyExpandBlocked)}
        Text("Location sharing is used for nearby discovery. Your city is shared only when Show my city is enabled; exact coordinates are never shown to other members. Private browsing hides profile visits and requires Premium. Android notification permission can also be changed in system settings.",color=Muted,style=MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){OutlinedButton(dismiss,Modifier.weight(1f)){Text("Cancel")};ElectricButton(onClick={saving=true;vm.runTask{try{ApiClient.request("preferences",HttpMethod.Patch,buildJsonObject{put("showAge",showAge);put("showPosition",showPosition);put("hideOnline",hideOnline);put("hideDistance",hideDistance);put("showCity",locationSharing&&showCity);put("pauseDiscovery",pauseDiscovery);put("browsePrivately",canBrowsePrivately&&browsePrivately);put("markChattedOnGrid",markChatted);put("showGridMessageCount",showUnread);put("allowMessages",allowMessages);put("allowRequests",allowMessages&&allowRequests);put("allowReadReceipts",readReceipts);put("notifications",notifications);put("crushAlerts",crushAlerts);put("notificationPreview",preview)});vm.refresh();Presence.reconnect();dismiss()}finally{saving=false}}},modifier=Modifier.weight(1f),enabled=!saving){if(saving)CircularProgressIndicator(Modifier.size(20.dp),color=Color.White,strokeWidth=2.dp)else Text("Save")}}
        Spacer(Modifier.height(28.dp))
    }
}

@Composable private fun BlockedMembersManager(vm:AppViewModel,initiallyExpanded:Boolean=false){
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    var members by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<JsonObject?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    fun refresh(){
        members=null
        vm.runTask {
            try {
                members=ApiClient.request("blocks").jsonArray.map { it.jsonObject }
                error=null
            } catch(e:Exception) {
                error=e.localizedMessage?:"Could not load blocked members."
            }
        }
    }
    LaunchedEffect(expanded) { if(expanded && members==null) refresh() }
    TextButton(onClick={expanded=!expanded}){
        Icon(Icons.Default.PersonOff,null,tint=Lavender)
        Spacer(Modifier.width(8.dp))
        Text(if(expanded)"Hide blocked members" else "Manage blocked members",color=Lavender)
    }
    if(expanded){
        Text("Unblocking may make you visible to each other again. Deleted chats and likes won't be restored.",color=Muted,style=MaterialTheme.typography.bodySmall)
        if(members==null && error==null) CircularProgressIndicator(Modifier.size(24.dp),color=Lavender)
        if(error!=null){
            Text(error!!,color=Color(0xFFFFB4AB))
            TextButton(onClick={refresh()}){Text("Try again")}
        }
        if(members?.isEmpty()==true) Text("You haven't blocked anyone.",color=Muted)
        members?.forEach { member ->
            val id=member.str("id")
            Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                Text(member.str("name"),color=Color.White,modifier=Modifier.weight(1f))
                OutlinedButton(onClick={pending=member},enabled=busyId==null){Text("Unblock")}
            }
        }
    }
    if(pending!=null){
        val member=pending!!
        AlertDialog(
            onDismissRequest={if(busyId==null)pending=null},
            title={Text("Unblock ${member.str("name")}?")},
            text={Text("You may see each other in discovery again. Previous likes and conversations won't be restored.")},
            confirmButton={
                TextButton(onClick={
                    val id=member.str("id")
                    busyId=id
                    vm.runTask {
                        try {
                            val response=ApiClient.request("blocks/$id",HttpMethod.Delete).jsonObject
                            if(response.bool("blocked")) throw IllegalStateException("The server did not confirm unblocking.")
                            members=members?.filterNot { it.str("id")==id }
                            pending=null
                            error=null
                        } catch(e:Exception) {
                            pending=null
                            error=e.localizedMessage?:"Could not unblock member."
                        } finally {busyId=null}
                    }
                },enabled=busyId==null){Text("Unblock")}
            },
            dismissButton={TextButton(onClick={pending=null},enabled=busyId==null){Text("Keep blocked")}}
        )
    }
}

@Composable private fun SelectField(label:String,value:String,options:List<String>,display:(String)->String={if(it.isBlank())"Not specified" else it},select:(String)->Unit){var expanded by remember{mutableStateOf(false)};ExposedDropdownMenuBox(expanded,{expanded=it}){OutlinedTextField(value=display(value),onValueChange={},readOnly=true,label={Text(label)},trailingIcon={Icon(if(expanded)Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,null)},modifier=Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable));ExposedDropdownMenu(expanded,{expanded=false}){options.forEach{option->DropdownMenuItem({Text(display(option))},{select(option);expanded=false})}}}}
@Composable private fun MultiChoiceField(label:String,options:List<String>,selected:Set<String>,maximum:Int,toggle:(String)->Unit){Column(Modifier.fillMaxWidth()){Text("$label - ${selected.size}/$maximum",color=Lavender,fontWeight=FontWeight.SemiBold);Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){options.forEach{option->FilterChip(option in selected,{toggle(option)},label={Text(option)},enabled=option in selected||selected.size<maximum)}}}}
@Composable private fun EditorSection(title:String,content:@Composable ColumnScope.()->Unit){Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(10.dp)){Text(title,color=Lavender,fontWeight=FontWeight.Bold);content()}}
private val defaultProfileAvatars = listOf(
    "bearded-portrait" to "Bearded portrait", "dad-bod" to "Dad bod",
    "flexing-arm" to "Flexing arm", "sculpted-torso" to "Sculpted torso",
    "crossed-legs" to "Crossed legs", "muscular-torso" to "Muscular torso",
    "muscular-back" to "Muscular back", "double-arrow" to "Double arrow",
    "arrow-down" to "Downward arrow", "arrow-up" to "Upward arrow",
    "double-arrow-up" to "Slanted double arrow",
    "double-arrow-down" to "Reverse slanted double arrow"
)
@Composable private fun ProfileEditor(vm:AppViewModel,openPremium:()->Unit,dismiss:()->Unit){
    val user=vm.user.value;val profile=user?.objectOrNull("profile");var photos by remember{mutableStateOf(user?.array("photos")?:JsonArray(emptyList()))}
    var photoBusy by remember{mutableStateOf(false)}
    var showAvatarPicker by remember{mutableStateOf(false)}
    var name by remember{mutableStateOf(profile?.str("displayName").orEmpty())};var bio by remember{mutableStateOf(profile?.str("bio").orEmpty())};var gender by remember{mutableStateOf(profile?.strOrNull("gender")?:"Not specified")};var identity by remember{mutableStateOf(profile?.strOrNull("identity").orEmpty())};var pronouns by remember{mutableStateOf(profile?.strOrNull("pronouns")?:"Prefer not to say")};var position by remember{mutableStateOf(profile?.strOrNull("position")?:"Prefer not to say")};var cut by remember{mutableStateOf(profile?.strOrNull("circumcisionStatus")?:"Do not show")};var bodyType by remember{mutableStateOf(profile?.strOrNull("bodyType")?:"Do not show")};var relationship by remember{mutableStateOf(profile?.strOrNull("relationshipStatus")?:"Do not show")};var catchMeAt by remember{mutableStateOf(profile?.strOrNull("catchMeAt").orEmpty())};
    var ethnicityOptions by remember { mutableStateOf<List<String>>(emptyList()) }
    val bodyHairOptions=listOf("Prefer not to say","No visible body hair","Some body hair","Moderate body hair","A lot of body hair")
    val religionOptions=listOf("Prefer not to say","African traditional religions","Buddhism","Christianity","Hinduism","Islam","Judaism","Sikhism","Other religion","Spiritual, not religious","Agnostic","Atheist","No religion")
    var race by remember{mutableStateOf(profile?.strOrNull("race")?.let(::canonicalEthnicity)?:"Prefer not to say")};var bodyHair by remember{mutableStateOf(profile?.strOrNull("bodyHair").orEmpty().takeIf{it in bodyHairOptions}?:"Prefer not to say")};var religion by remember{mutableStateOf(profile?.strOrNull("religion").orEmpty().takeIf{it in religionOptions}?:"Prefer not to say")};var interests by remember{mutableStateOf(profile?.array("interests")?.joinToString(", "){it.jsonPrimitive.content}.orEmpty())};var tags by remember{mutableStateOf(profile?.array("tags")?.joinToString(", "){it.jsonPrimitive.content}.orEmpty())}
    LaunchedEffect(Unit){runCatching{fetchEthnicityOptions()}.onSuccess{options->ethnicityOptions=options;if(race !in options)race=options.firstOrNull()?:"Prefer not to say"}}
    var intentions by remember{mutableStateOf(profile?.array("intentions")?.mapNotNull{it.jsonPrimitive.contentOrNull}?.toSet()?:emptySet())};var tribes by remember{mutableStateOf(profile?.strOrNull("clanTribe")?.split(',')?.map{it.trim()}?.filter{it.isNotBlank()}?.toSet()?:emptySet())};var kinks by remember{mutableStateOf(profile?.array("kinks")?.mapNotNull{it.jsonPrimitive.contentOrNull}?.toSet()?:emptySet())}
    var height by remember{mutableStateOf(profile?.get("heightCm")?.jsonPrimitive?.intOrNull?.toString().orEmpty())};var weight by remember{mutableStateOf(profile?.get("weightKg")?.jsonPrimitive?.intOrNull?.toString().orEmpty())};var hivStatus by remember{mutableStateOf(profile?.strOrNull("hivStatus")?:"Do not show")};var hivDate by remember{mutableStateOf(profile?.strOrNull("hivLastTestDate")?.take(10).orEmpty())};var prep by remember{mutableStateOf(profile?.strOrNull("prepStatus").orEmpty())};var visible by remember{mutableStateOf(profile?.get("visible")?.jsonPrimitive?.booleanOrNull?:true)}
    val social=profile?.objectOrNull("socialLinks");var instagram by remember{mutableStateOf(social?.strOrNull("instagram").orEmpty())};var facebook by remember{mutableStateOf(social?.strOrNull("facebook").orEmpty())};var tiktok by remember{mutableStateOf(social?.strOrNull("tiktok").orEmpty())};var xLink by remember{mutableStateOf(social?.strOrNull("x").orEmpty())};var snapchat by remember{mutableStateOf(social?.strOrNull("snapchat").orEmpty())};var website by remember{mutableStateOf(social?.strOrNull("website").orEmpty())};var saving by remember{mutableStateOf(false)}
    val context=LocalContext.current
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()){uris->if(uris.isNotEmpty())vm.runTask{try{val limit=vm.entitlements.value?.int("maxProfilePhotos")?:5;require(uris.size+photos.size<=limit){"Your plan allows $limit profile photos. Select up to ${(limit-photos.size).coerceAtLeast(0)} more."};uris.forEach{uploadFileFromUri(context,it,"profiles/photos","photo")}}finally{vm.refresh();photos=vm.user.value?.array("photos")?:JsonArray(emptyList())}}}
    fun chooseAvatar(id:String){photoBusy=true;vm.runTask{try{ApiClient.request("profiles/avatars",HttpMethod.Post,buildJsonObject{put("avatar",id)});vm.refresh();photos=vm.user.value?.array("photos")?:JsonArray(emptyList());showAvatarPicker=false}finally{photoBusy=false}}}
    fun makePrimary(photo:JsonObject){photoBusy=true;vm.runTask{try{ApiClient.request("profiles/photos/${photo.str("id")}/primary",HttpMethod.Patch);vm.refresh();photos=vm.user.value?.array("photos")?:JsonArray(emptyList())}finally{photoBusy=false}}}
    fun movePhoto(from:Int,to:Int){if(to !in photos.indices||from==to)return;val next=photos.toMutableList().apply{add(to,removeAt(from))};photoBusy=true;vm.runTask{try{ApiClient.request("profiles/photos/reorder",HttpMethod.Patch,buildJsonObject{put("photoIds",buildJsonArray{next.forEach{add(it.jsonObject.str("id"))}})});vm.refresh();photos=vm.user.value?.array("photos")?:JsonArray(emptyList())}finally{photoBusy=false}}}
    val genderOptions=listOf("Male","Cis Male","Trans Male","Non-Binary","Man","Woman","Non-binary","Not specified");val intentionOptions=listOf("Friends","Networking","Fun","Relationship","The Love of My Life","DL");val pronounOptions=listOf("He/Him/His","She/Her/Hers","They/Them/Theirs","Ze/Hir/Hirs","Ze/Zir/Zirs","Use my name only","Ask me","Prefer not to say");val tribeOptions=listOf("Bear","Clean Cut","Daddy","Discreet","Geek","Interracial","Jock","Leather","Otter","Poz","Rugged","Trans","Twink","Sober");val kinkOptions=listOf("Group","Couples","One on One","Oral Only","Threesomes","Public","BDSM","Slave/Master","Toy Fun")
    androidx.compose.ui.window.Dialog(onDismissRequest=dismiss,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
    Column(Modifier.fillMaxSize().background(Panel).navigationBarsPadding().imePadding()){
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){IconButton(dismiss){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back",tint=Color.White)};Text("Edit profile",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,color=Color.White);Spacer(Modifier.width(48.dp))}
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        EditorSection("Profile photos"){
            val primaryId=photos.map{it.jsonObject}.firstOrNull{it.str("moderationStatus")=="APPROVED"}?.str("id")
            if(photos.isNotEmpty())Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp)){photos.forEachIndexed{index,item->val photo=item.jsonObject;val approved=photo.str("moderationStatus")=="APPROVED";val primary=photo.str("id")==primaryId;Column(Modifier.width(132.dp).border(if(primary)2.dp else 1.dp,if(primary)Electric else Color.White.copy(alpha=.14f),RoundedCornerShape(16.dp)).padding(5.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){Box{ProtectedMediaImage(authenticatedImageModel(photo.strOrNull("url")),null,Modifier.fillMaxWidth().height(142.dp).clip(RoundedCornerShape(12.dp)),contentScale=ContentScale.Crop);IconButton({photoBusy=true;vm.runTask{try{ApiClient.request("profiles/photos/${photo.str("id")}",HttpMethod.Delete);vm.refresh();photos=vm.user.value?.array("photos")?:JsonArray(emptyList())}finally{photoBusy=false}}},Modifier.align(Alignment.TopEnd).size(30.dp).background(Color.Black.copy(alpha=.7f),CircleShape),enabled=!photoBusy){Icon(Icons.Default.Close,"Remove photo",tint=Color.White,modifier=Modifier.size(17.dp))};if(primary)Text("PRIMARY",color=Color.White,style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold,modifier=Modifier.align(Alignment.BottomStart).padding(6.dp).background(Electric,RoundedCornerShape(50)).padding(horizontal=7.dp,vertical=3.dp))};Text(if(approved)if(primary)"Default photo" else "Approved" else photo.str("moderationStatus").lowercase().replaceFirstChar{it.uppercase()},color=if(primary)Lavender else Muted,style=MaterialTheme.typography.labelSmall);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){IconButton({movePhoto(index,index-1)},enabled=!photoBusy&&index>0){Icon(Icons.Default.ChevronLeft,"Move left")};IconButton({movePhoto(index,index+1)},enabled=!photoBusy&&index<photos.lastIndex){Icon(Icons.Default.ChevronRight,"Move right")}};OutlinedButton({makePrimary(photo)},Modifier.fillMaxWidth(),enabled=!photoBusy&&approved&&!primary,contentPadding=PaddingValues(horizontal=5.dp,vertical=2.dp)){Icon(Icons.Default.Star,null,Modifier.size(16.dp));Text(if(primary)" Primary" else " Make primary",style=MaterialTheme.typography.labelSmall)}}}};Text("Use the arrows to arrange your photos. Your primary approved photo appears first on your profile.",color=Muted,style=MaterialTheme.typography.bodySmall);OutlinedButton({picker.launch("image/*")},Modifier.fillMaxWidth(),enabled=!photoBusy){Icon(Icons.Default.AddPhotoAlternate,null);Text(" Add profile photo")};OutlinedButton({showAvatarPicker=true},Modifier.fillMaxWidth(),enabled=!photoBusy){Icon(Icons.Default.AccountCircle,null);Text(" Choose an AFTRHRS avatar")}}
        if(showAvatarPicker) AlertDialog(
            onDismissRequest={if(!photoBusy)showAvatarPicker=false},
            title={Text("Choose an AFTRHRS avatar")},
            text={Column(Modifier.heightIn(max=470.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text("Illustrated avatars are approved immediately. Your existing photos stay in place.",color=Muted)
                defaultProfileAvatars.chunked(2).forEach{pair->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    pair.forEach{(id,label)->Column(Modifier.weight(1f).clickable(enabled=!photoBusy){chooseAvatar(id)},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)){
                        ProtectedMediaImage(authenticatedImageModel("/default-avatars/$id.webp"),label,Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)),contentScale=ContentScale.Crop)
                        Text(label,color=Color.White,style=MaterialTheme.typography.labelSmall)
                    }}
                    if(pair.size==1)Spacer(Modifier.weight(1f))
                }}
                if(photoBusy)LinearProgressIndicator(Modifier.fillMaxWidth())
            }},
            confirmButton={TextButton({showAvatarPicker=false},enabled=!photoBusy){Text("Close")}}
        )
        EditorSection("Your profile"){OutlinedTextField(name,{name=it.take(40)},label={Text("Display name")},modifier=Modifier.fillMaxWidth());SelectField("Gender",gender,genderOptions,select={gender=it});MultiChoiceField("Looking for",intentionOptions,intentions,3){intentions=if(it in intentions)intentions-it else intentions+it};OutlinedTextField(bio,{bio=it.take(500)},label={Text("Bio")},minLines=4,modifier=Modifier.fillMaxWidth());PrivacyToggle("Visible in discovery",visible){visible=it}}
        EditorSection("Bucket List · Premium") { BucketListEditorSection(openPremium) }
        EditorSection("Identity"){SelectField("Identity",identity,listOf("","Gay","Bisexual","Straight"),select={identity=it});SelectField("Pronouns",pronouns,pronounOptions,select={pronouns=it});SelectField("Position",position,listOf("Prefer not to say","Top","Top / Vers","Vers","Bottom / Vers","Bottom","Side"),select={position=it});SelectField("Cut / Uncut",cut,listOf("Do not show","Cut","Uncut"),select={cut=it});SelectField("Body type",bodyType,listOf("Do not show","Toned","Average","Large","Muscular","Slim","Stocky"),select={bodyType=it});SelectField("Relationship",relationship,listOf("Do not show","Committed","Dating","Engaged","Exclusive","Married","Open Relationship","Partnered","Single"),select={relationship=it});SelectField("Catch me at",catchMeAt,listOf("","My place","Your place","Coffee shop","Public area","Other"),select={catchMeAt=it});}
        EditorSection("About you"){SelectField("Ethnicity",race,ethnicityOptions,select={race=it});SelectField("Body hair",bodyHair,bodyHairOptions,select={bodyHair=it});SelectField("Religion",religion,religionOptions,select={religion=it});MultiChoiceField("Tribes",tribeOptions,tribes,3){tribes=if(it in tribes)tribes-it else tribes+it};OutlinedTextField(interests,{interests=it},label={Text("Interests, comma separated · max 12")},modifier=Modifier.fillMaxWidth());OutlinedTextField(tags,{tags=it},label={Text("Tags, comma separated · max 10")},modifier=Modifier.fillMaxWidth());MultiChoiceField("Kinks",kinkOptions,kinks,3){kinks=if(it in kinks)kinks-it else kinks+it}}
        EditorSection("Physical & sexual health"){Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(height,{height=it.filter(Char::isDigit).take(3)},label={Text("Height cm")},modifier=Modifier.weight(1f));OutlinedTextField(weight,{weight=it.filter(Char::isDigit).take(3)},label={Text("Weight kg")},modifier=Modifier.weight(1f))};SelectField("HIV status",hivStatus,listOf("Do not show","Negative","Positive","Positive, Undetectable","Lets chat about it"),select={hivStatus=it});OutlinedTextField(hivDate,{hivDate=it.take(10)},label={Text("Last test date · YYYY-MM-DD")},modifier=Modifier.fillMaxWidth());SelectField("PrEP status",prep,listOf("","On PrEP","Not on PrEP"),select={prep=it})}
        EditorSection("Social links"){listOf("Instagram" to instagram,"Facebook" to facebook,"TikTok" to tiktok,"X" to xLink,"Snapchat" to snapchat,"Website" to website).forEach{(label,value)->OutlinedTextField(value,{next->when(label){"Instagram"->instagram=next;"Facebook"->facebook=next;"TikTok"->tiktok=next;"X"->xLink=next;"Snapchat"->snapchat=next;else->website=next}},label={Text("$label handle or URL")},modifier=Modifier.fillMaxWidth())}}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){OutlinedButton(dismiss,Modifier.weight(1f)){Text("Cancel")};ElectricButton({val parsedInterests=interests.split(',').map{it.trim()}.filter{it.isNotBlank()}.distinct().take(12);val parsedTags=tags.split(',').map{it.trim().removePrefix("#")}.filter{it.isNotBlank()}.distinctBy{it.lowercase()}.take(10);saving=true;vm.runTask{try{ApiClient.request("profiles/me",HttpMethod.Patch,buildJsonObject{put("displayName",name.trim());put("bio",bio.trim());put("gender",gender);put("identity",identity);put("pronouns",pronouns);put("position",position);put("circumcisionStatus",cut);put("bodyType",bodyType);put("relationshipStatus",relationship);put("catchMeAt",catchMeAt);put("race",race.trim());put("bodyHair",bodyHair.trim());put("religion",religion.trim());put("clanTribe",tribes.sorted().joinToString(","));put("interests",buildJsonArray{parsedInterests.forEach{add(it)}});put("tags",buildJsonArray{parsedTags.forEach{add(it)}});put("intentions",buildJsonArray{intentions.forEach{add(it)}});put("kinks",buildJsonArray{kinks.forEach{add(it)}});put("heightCm",height.toIntOrNull()?.let{JsonPrimitive(it)}?:JsonNull);put("weightKg",weight.toIntOrNull()?.let{JsonPrimitive(it)}?:JsonNull);put("hivStatus",hivStatus);put("hivLastTestDate",hivDate.takeIf{it.isNotBlank()}?.let{JsonPrimitive(it)}?:JsonNull);put("prepStatus",prep.takeIf{it.isNotBlank()}?.let{JsonPrimitive(it)}?:JsonNull);put("visible",visible);put("socialLinks",buildJsonObject{put("instagram",instagram.trim());put("facebook",facebook.trim());put("tiktok",tiktok.trim());put("x",xLink.trim());put("snapchat",snapchat.trim());put("website",website.trim())})});vm.refresh();dismiss()}finally{saving=false}}},Modifier.weight(1f),enabled=!saving&&name.trim().length>=2){if(saving)CircularProgressIndicator(Modifier.size(20.dp),color=Color.White,strokeWidth=2.dp)else Text("Save")}}
        Spacer(Modifier.height(28.dp))
    }}}
}

@Composable private fun SharedGalleries(vm:AppViewModel,dismiss:()->Unit){
    val context=LocalContext.current
    var owned by remember{mutableStateOf<JsonArray>(JsonArray(emptyList()))}
    var received by remember{mutableStateOf<JsonArray>(JsonArray(emptyList()))}
    var opened by remember{mutableStateOf<JsonObject?>(null)}
    var selected by remember{mutableStateOf<String?>(null)}
    var newTitle by remember{mutableStateOf("")}
    var confirmGalleryDelete by remember{mutableStateOf(false)}
    var confirmPhotoDelete by remember{mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    suspend fun reload(){
        val result=ApiClient.request("private-galleries")
        owned=if(result is JsonArray)result else result.jsonObject.array("items")
        received=ApiClient.request("private-galleries/sharing").jsonObject.array("sharedWithMe")
    }
    LaunchedEffect(Unit){vm.runTask{reload()}}
    opened?.let{SharedGalleryViewer(it,vm){opened=null};return}
    val gallery=owned.firstOrNull{it.jsonObject.str("id")==selected}?.jsonObject
    val upload=rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()){uris->
        val galleryId=selected
        if(uris.isNotEmpty() && galleryId!=null)vm.runTask{
            busy=true
            try{
                val existing=gallery?.array("photos")?.size?:0
                require(uris.size+existing<=10){"A gallery holds up to 10 photos. Select up to ${(10-existing).coerceAtLeast(0)} more."}
                uris.forEach{uploadFileFromUri(context,it,"private-galleries/$galleryId/photos","photo")}
            }finally{reload();busy=false}
        }
    }
    BackHandler(onBack={if(selected!=null)selected=null else dismiss()})
        Column(Modifier.fillMaxSize().background(Panel).padding(16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                IconButton({if(selected!=null)selected=null else dismiss()}){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")}
                Text(gallery?.str("title")?:"My Vaults",Modifier.weight(1f),color=Color.White,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge)
                IconButton(dismiss){Icon(Icons.Default.Close,"Close")}
            }
            if(gallery==null){
                Row(verticalAlignment=Alignment.CenterVertically){
                    OutlinedTextField(newTitle,{newTitle=it.take(60)},Modifier.weight(1f),label={Text("Vault name")},singleLine=true)
                    IconButton({vm.runTask{busy=true;try{
                        val created=ApiClient.request("private-galleries",HttpMethod.Post,obj("title" to newTitle.trim())).jsonObject
                        newTitle="";reload();selected=created.str("id")
                    }finally{busy=false}}},enabled=newTitle.isNotBlank()&&!busy){Icon(Icons.Default.AddCircle,"Create gallery",tint=Lavender)}
                }
                Text("Your vaults",color=Lavender,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=12.dp))
                LazyColumn(Modifier.weight(1f)){
                    items(owned.size){index->
                        val g=owned[index].jsonObject
                        ListItem(content={Text(g.str("title"))},supportingContent={Text("${g.array("photos").size} photos")},trailingContent={Icon(Icons.Default.ChevronRight,null)},modifier=Modifier.clickable{selected=g.str("id")})
                    }
                    item{Text("Vaults shared with you",color=Lavender,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=16.dp))}
                    items(received.size,key={index->received[index].jsonObject.str("id")}){index->
                        val g=received[index].jsonObject
                        ListItem(content={Text(g.str("title"))},supportingContent={Text("From ${g.objectOrNull("owner")?.str("name").orEmpty()}")},trailingContent={Icon(Icons.Default.ChevronRight,null)},modifier=Modifier.clickable{vm.runTask{runCatching{ApiClient.request("private-galleries/${g.str("id")}/view").jsonObject}.onSuccess{opened=it}.onFailure{vm.error.value=it.message?:"This Vault could not be opened."}}})
                    }
                }
            }else{
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(onClick={upload.launch("image/*")},enabled=!busy){Icon(Icons.Default.AddPhotoAlternate,null);Text(" Add photos")}
                    OutlinedButton(onClick={confirmGalleryDelete=true},enabled=!busy){Icon(Icons.Default.Delete,null);Text(" Delete Vault")}
                }
                val photos=gallery.array("photos")
                Text("${photos.size} photos · Use arrows to reorder",color=Muted)
                LazyColumn(Modifier.weight(1f)){
                    items(photos.size){index->
                        val photo=photos[index].jsonObject
                        Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                            ProtectedMediaImage(authenticatedImageModel(photo.str("url")),null,Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),contentScale=ContentScale.Crop)
                            Spacer(Modifier.weight(1f))
                            IconButton({vm.runTask{busy=true;try{
                                val ids=photos.map{it.jsonObject.str("id")}.toMutableList()
                                java.util.Collections.swap(ids,index,index-1)
                                ApiClient.request("private-galleries/$selected/reorder",HttpMethod.Post,obj("photoIds" to ids));reload()
                            }finally{busy=false}}},enabled=index>0&&!busy){Icon(Icons.Default.KeyboardArrowUp,"Move up")}
                            IconButton({vm.runTask{busy=true;try{
                                val ids=photos.map{it.jsonObject.str("id")}.toMutableList()
                                java.util.Collections.swap(ids,index,index+1)
                                ApiClient.request("private-galleries/$selected/reorder",HttpMethod.Post,obj("photoIds" to ids));reload()
                            }finally{busy=false}}},enabled=index<photos.lastIndex&&!busy){Icon(Icons.Default.KeyboardArrowDown,"Move down")}
                            IconButton({confirmPhotoDelete=photo.str("id")},enabled=!busy){Icon(Icons.Default.Delete,"Remove photo",tint=Color.Red)}
                        }
                    }
                }
            }
        }
    if(confirmGalleryDelete)AlertDialog(onDismissRequest={confirmGalleryDelete=false},title={Text("Delete Vault?")},text={Text("The Vault and its photos will be deleted and access revoked.")},confirmButton={TextButton({confirmGalleryDelete=false;vm.runTask{busy=true;try{ApiClient.request("private-galleries/$selected",HttpMethod.Delete);selected=null;reload()}finally{busy=false}}}){Text("Delete",color=Color.Red)}},dismissButton={TextButton({confirmGalleryDelete=false}){Text("Cancel")}})
    confirmPhotoDelete?.let{photoId->
        AlertDialog(onDismissRequest={confirmPhotoDelete=null},title={Text("Remove photo?")},text={Text("Remove this photo from the Vault?")},confirmButton={TextButton({confirmPhotoDelete=null;vm.runTask{busy=true;try{ApiClient.request("private-galleries/$selected/photos/$photoId",HttpMethod.Delete);reload()}finally{busy=false}}}){Text("Remove",color=Color.Red)}},dismissButton={TextButton({confirmPhotoDelete=null}){Text("Cancel")}})
    }
}

private fun chatMessageTimestamp(raw:String):String = runCatching {
    val date=java.time.Instant.parse(raw)
    java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm",java.util.Locale.getDefault())
        .withZone(java.time.ZoneId.systemDefault()).format(date)
}.getOrElse { raw }

@Composable
private fun SafetyCentreScreen(vm:AppViewModel,onBack:()->Unit) {
    val context=LocalContext.current
    var showSupport by remember { mutableStateOf(false) }
    BackHandler { if(showSupport) showSupport=false else onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack,contentDescription="Back") }
            Text("Safety Centre",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,color=Color.White)
        }
        Text("Practical tools and clear policies for safer connections. No platform can guarantee safety; you can report concerns at any time.",color=Muted)
        SafetyCentreCard("Report or block", "Report profiles, profile photos, direct or group messages, shared media, status posts and behaviour from the relevant screen. Blocking stops further interaction where supported. Reports are reviewed by the AFTRHRS Trust Team and are available to every member.")
        SafetyCentreCard("Child safety response", "AFTRHRS is for adults aged 18 and over. We prohibit CSAE, CSAM, grooming and sexual solicitation of minors. When a child-safety report is accepted, an active reported account is immediately suspended and its sessions are revoked while a restricted case is investigated. If the report identifies supported media, member access to that item is blocked too. Suspension is a precaution, not a final finding.")
        SafetyCentreCard("Preservation and investigation", "The restricted case records relevant identifiers and an audit history. Access is limited to authorised safety staff. Records are retained under applicable law and documented retention requirements. A media restriction blocks member access and routine AFTRHRS application cleanup, but does not itself create a storage-provider legal hold. Staff record lawful preservation instructions and review deadlines in the Child Safety Centre. Do not download, screenshot, copy, forward or attach suspected illegal material.")
            SafetyCentreCard("Referrals", "For confirmed CSAM, authorised AFTRHRS safety staff submit a report to NCMEC or the relevant regional authority as applicable, then record the external submission in the restricted case. Other matters are sent through a competent authority's reporting channel when applicable law or the facts require or warrant it. The app does not automatically transmit reports. The route depends on location and jurisdiction; it may include SAPS, the FBI or another local or national authority. INTERPOL coordination goes through national law enforcement; not every unverified report is sent to every agency.")
            SafetyCentreCard("Removal after review", "If a case is substantiated, confirmed prohibited media remains blocked. Authorised staff can remove the stored file through the Child Safety Centre after any documented preservation obligation has ended; the action is recorded in the audit history.")
        SafetyCentreCard("Review and privacy", "Reports are handled confidentially and reporter identity is not shared with the reported member except where the law requires it. Contact AFTRHRS Support to request a review of an account restriction. Substantiated CSAE or CSAM violations result in permanent account termination.")
        OutlinedButton(onClick={PublicLinks.open(context,PublicLinks.CHILD_SAFETY_STANDARDS){vm.error.value="Unable to open the Child Safety Standards."}},modifier=Modifier.fillMaxWidth()) { Text("Read Child Safety Standards") }
        OutlinedButton(onClick={PublicLinks.open(context,PublicLinks.COMMUNITY_GUIDELINES){vm.error.value="Unable to open the Community Guidelines."}},modifier=Modifier.fillMaxWidth()) { Text("Read Community Guidelines") }
        ElectricButton({showSupport=true},Modifier.fillMaxWidth()) { Text("Contact Safety & Support") }
    }
    if(showSupport) SupportRequestDialog(vm,initialCategory="Child safety concern"){showSupport=false}
}

@Composable
private fun SafetyCentreCard(title:String,body:String) {
    Column(Modifier.fillMaxWidth().glassCard().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=Lavender)
        Text(body,color=Color.White)
    }
}
