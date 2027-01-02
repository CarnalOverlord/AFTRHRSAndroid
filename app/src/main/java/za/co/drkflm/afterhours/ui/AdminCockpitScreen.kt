package za.co.aftrhrs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.*
import za.co.aftrhrs.AppViewModel
import za.co.aftrhrs.data.ApiClient
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.delay

private data class AdminAudienceFilters(var platform:String="ALL",var tier:String="ALL",var billingProvider:String="ALL",var activity:String="ALL",var search:String="",var appVersion:String="") {
    fun query()=listOf("platform" to platform,"tier" to tier,"billingProvider" to billingProvider,"activity" to activity,"search" to search,"appVersion" to appVersion).joinToString("&"){(key,value)->"$key=${URLEncoder.encode(value,StandardCharsets.UTF_8.name())}"}
}

@Composable fun AdminCockpitScreen(vm:AppViewModel,dismiss:()->Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var filters by remember { mutableStateOf(AdminAudienceFilters()) }
    var audience by remember { mutableStateOf<JsonObject?>(null) }
    var members by remember { mutableStateOf<JsonArray>(JsonArray(emptyList())) }
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var confirmSend by remember { mutableStateOf(false) }
    var selectedMember by remember { mutableStateOf<JsonObject?>(null) }
    var action by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("30") }
    var durationMenu by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        loading=true
        try {
            audience=ApiClient.request("admin/system-announcements?${filters.query()}").jsonObject
            members=ApiClient.request("admin/users").jsonArray
        } catch(e:Exception) { notice=e.message ?: "Unable to load admin data" }
        finally { loading=false }
    }
    LaunchedEffect(filters) { delay(350); load() }
    val eligibleIds=remember(audience) { audience?.cockpitArray("recipients")?.mapNotNull { it.jsonObject.cockpitStrOrNull("id") }?.toSet().orEmpty() }
    val eligibleMembers=remember(members,eligibleIds) { members.map { it.jsonObject }.filter { it.cockpitStr("role")=="USER" && it.cockpitStr("status")=="ACTIVE" && it.cockpitStr("id") in eligibleIds } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(18.dp),horizontalArrangement=Arrangement.SpaceBetween){Column(Modifier.weight(1f)){Text("Admin tools",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=Color.White);Text("Official messages and member Premium access",color=Muted)};TextButton(dismiss){Text("Back")}}
        TabRow(selectedTabIndex=tab) { Tab(tab==0,{tab=0},text={Text("System message")},icon={Icon(Icons.Default.Campaign,null)}); Tab(tab==1,{tab=1},text={Text("Members")},icon={Icon(Icons.Default.People,null)}) }
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            item { AdminAudienceControls(filters, onChanged={ filters=it },count=audience?.cockpitInt("count") ?: 0,loading=loading) }
            if(tab==0) {
                item { Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("Compose system message",fontWeight=FontWeight.Bold,color=Color.White)
                    OutlinedTextField(title,{title=it},label={Text("Subject")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(message,{message=it},label={Text("Message")},minLines=6,maxLines=12,modifier=Modifier.fillMaxWidth())
                    Text("Subject ${title.trim().length}/100 · message ${message.trim().length}/900",color=Muted,style=MaterialTheme.typography.bodySmall)
                    Text("Official one-way message from The Cockpit. Replies are disabled.",color=Muted,style=MaterialTheme.typography.bodySmall)
                    ElectricButton({confirmSend=true},Modifier.fillMaxWidth(),enabled=!sending&&!loading&&(audience?.cockpitInt("count")?:0)>0&&title.trim().length in 3..100&&message.trim().length in 10..900){Icon(Icons.Default.Send,null);Text(" Send to ${audience?.cockpitInt("count")?:0} members")}
                } }
            } else {
                item { Text("Matching members · ${eligibleMembers.size}",fontWeight=FontWeight.Bold,color=Lavender) }
                if(loading) item { Box(Modifier.fillMaxWidth().padding(32.dp)){CircularProgressIndicator()} }
                else if(eligibleMembers.isEmpty()) item { Text("No members match these filters.",Modifier.padding(20.dp),color=Muted) }
                items(eligibleMembers,key={it.cockpitStr("id")}) { member -> AdminPremiumMemberCard(member,vm,{chosen,durationChosen->selectedMember=chosen;duration=durationChosen;action="gift"},{chosen->selectedMember=chosen;action="revoke"}) }
            }
        }
    }
    if(confirmSend) AlertDialog(onDismissRequest={confirmSend=false},title={Text("Send system message?")},text={Text("Send this non-replyable message to ${audience?.cockpitInt("count")?:0} members matching the current filters?")},confirmButton={TextButton(onClick={confirmSend=false;sending=true;vm.runTask{try{val result=ApiClient.request("admin/system-announcements",HttpMethod.Post,buildJsonObject{put("title",title.trim());put("message",message.trim());put("confirmation","SEND ANDROID ANNOUNCEMENT");put("expectedCount",audience?.cockpitInt("count")?:0);put("filters",buildJsonObject{put("platform",filters.platform);put("tier",filters.tier);put("billingProvider",filters.billingProvider);put("activity",filters.activity);put("search",filters.search);put("appVersion",filters.appVersion)})}).jsonObject;notice="Delivered to ${result.cockpitInt("delivered")} of ${result.cockpitInt("eligible")} eligible members.";title="";message="";load()}catch(e:Exception){notice=e.message?:"Message delivery failed"}finally{sending=false}}}){Text("Send")}},dismissButton={TextButton({confirmSend=false}){Text("Cancel")}})
    if(selectedMember!=null) AlertDialog(onDismissRequest={selectedMember=null;action=""},title={Text(if(action=="gift")"Gift Premium" else "Revoke Premium")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){Text(selectedMember?.cockpitObjectOrNull("profile")?.cockpitStrOrNull("displayName")?:selectedMember?.cockpitStr("email")?:"Member");if(action=="gift"){Text("Choose gift duration");Box { OutlinedButton({durationMenu=true}){Text(if(duration=="permanent")"Permanent" else "$duration days")};DropdownMenu(durationMenu,{durationMenu=false}){listOf("7","30","90","365","permanent").forEach{value->DropdownMenuItem(text={Text(if(value=="permanent")"Permanent" else "$value days")},onClick={duration=value;durationMenu=false})}} }} else Text("Revoke this Premium entitlement? Store subscriptions cannot be revoked here.")}},confirmButton={TextButton(onClick={val chosen=selectedMember;val chosenAction=action;selectedMember=null;action="";if(chosen!=null)vm.runTask{try{if(chosenAction=="gift"){ApiClient.request("admin/users/${chosen.cockpitStr("id")}/premium-gift",HttpMethod.Patch,buildJsonObject{put("duration",duration);put("reason","Admin Android Premium gift")});notice="Premium gift sent. The member has been notified."}else{ApiClient.request("admin/users/${chosen.cockpitStr("id")}/premium-revoke",HttpMethod.Patch,buildJsonObject{put("reason","Admin Android Premium gift revoked")});notice="Premium revoked."};load()}catch(e:Exception){notice=e.message?:"Premium action failed"}}}){Text(if(action=="gift")"Gift" else "Revoke")}},dismissButton={TextButton({selectedMember=null;action=""}){Text("Cancel")}})
    notice?.let { messageText-> AlertDialog(onDismissRequest={notice=null},title={Text("Admin tools")},text={Text(messageText)},confirmButton={TextButton({notice=null}){Text("OK")}}) }
}

@Composable private fun AdminAudienceControls(filters:AdminAudienceFilters,onChanged:(AdminAudienceFilters)->Unit,count:Int,loading:Boolean){Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(9.dp)){Row { Icon(Icons.Default.FilterAlt,null,tint=Lavender);Spacer(Modifier.width(8.dp));Text("Audience filters",fontWeight=FontWeight.Bold,color=Color.White) };AudienceMenu("Device type",filters.platform,listOf("ALL" to "All devices","ANDROID" to "Android","IOS" to "iOS","WEB" to "Web / PWA")){onChanged(filters.copy(platform=it))};AudienceMenu("Membership",filters.tier,listOf("ALL" to "All tiers","FREE" to "Free","PREMIUM" to "Premium")){onChanged(filters.copy(tier=it))};AudienceMenu("Billing source",filters.billingProvider,listOf("ALL" to "All providers","apple" to "Apple","google" to "Google","demo" to "Demo","admin_gift" to "Gifted")){onChanged(filters.copy(billingProvider=it))};AudienceMenu("Last active",filters.activity,listOf("ALL" to "Any time","ONLINE" to "Online","7D" to "Last 7 days","30D" to "Last 30 days","INACTIVE" to "Inactive over 30 days")){onChanged(filters.copy(activity=it))};OutlinedTextField(filters.search,{onChanged(filters.copy(search=it))},label={Text("Member name or email")},singleLine=true,modifier=Modifier.fillMaxWidth());OutlinedTextField(filters.appVersion,{onChanged(filters.copy(appVersion=it))},label={Text("App version (optional)")},singleLine=true,modifier=Modifier.fillMaxWidth());Text(if(loading)"Updating audience…" else "$count eligible members",color=Lavender,fontWeight=FontWeight.Bold) }}
@Composable private fun AudienceMenu(label:String,value:String,choices:List<Pair<String,String>>,changed:(String)->Unit){var expanded by remember{mutableStateOf(false)};Box(Modifier.fillMaxWidth()){OutlinedButton({expanded=true},Modifier.fillMaxWidth()){Text("$label · ${choices.firstOrNull{it.first==value}?.second?:value}",Modifier.weight(1f));Text("⌄")};DropdownMenu(expanded,{expanded=false},Modifier.fillMaxWidth(.86f)){choices.forEach{(key,title)->DropdownMenuItem(text={Text(title)},onClick={expanded=false;changed(key)})}}}}
@Composable private fun AdminPremiumMemberCard(member:JsonObject,vm:AppViewModel,gift:(JsonObject,String)->Unit,revoke:(JsonObject)->Unit){val subscription=member.cockpitObjectOrNull("subscription");val premium=subscription?.cockpitStr("tier")=="PREMIUM"&&subscription.cockpitBool("active")&&((subscription["endsAt"] as? JsonNull)!=null||subscription.cockpitStrOrNull("endsAt").isNullOrBlank()||runCatching{java.time.Instant.parse(subscription.cockpitStr("endsAt")).isAfter(java.time.Instant.now())}.getOrDefault(false));val gifted=premium&&subscription?.cockpitStr("provider")=="admin_gift";var menu by remember{mutableStateOf(false)};Column(Modifier.fillMaxWidth().glassCard(),verticalArrangement=Arrangement.spacedBy(6.dp)){Text(member.cockpitObjectOrNull("profile")?.cockpitStrOrNull("displayName")?:member.cockpitStr("email"),fontWeight=FontWeight.Bold,color=Color.White);Text(member.cockpitStr("email"),color=Muted,style=MaterialTheme.typography.bodySmall);Text("${if(premium)"PREMIUM" else "FREE"}${if(gifted)" · gifted" else ""}",color=if(premium)Lavender else Muted,fontWeight=FontWeight.Bold);Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){if(member.cockpitStr("role")=="USER"&&(!premium||gifted))Box{OutlinedButton({menu=true}){Icon(Icons.Default.Diamond,null);Text(if(gifted)" Extend gift" else " Gift Premium")};DropdownMenu(menu,{menu=false}){listOf("7","30","90","365","permanent").forEach{duration->DropdownMenuItem(text={Text(if(duration=="permanent")"Permanent" else "$duration days")},onClick={menu=false;gift(member,duration)})}}};if(vm.user.value?.cockpitStr("role")=="SUPER_ADMIN"&&member.cockpitStr("role")=="USER"&&premium)TextButton({revoke(member)}){Text("Revoke Premium",color=Color(0xFFFFA8B3))}}}}

private fun JsonObject.cockpitStr(key:String):String=this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.cockpitStrOrNull(key:String):String?=this[key]?.jsonPrimitive?.contentOrNull
private fun JsonObject.cockpitObjectOrNull(key:String):JsonObject?=this[key] as? JsonObject
private fun JsonObject.cockpitArray(key:String):JsonArray=this[key] as? JsonArray ?: JsonArray(emptyList())
private fun JsonObject.cockpitBool(key:String):Boolean=this[key]?.jsonPrimitive?.booleanOrNull ?: false
private fun JsonObject.cockpitInt(key:String):Int=this[key]?.jsonPrimitive?.intOrNull ?: 0
