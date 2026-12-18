package com.balabum2.floorp

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

private val Context.store by preferencesDataStore("floorp_settings")
private val bg = Color(0xFF101012)
private val panel = Color(0xFF19191D)
private val surface = Color(0xFF222227)
private val raised = Color(0xFF2B2B31)
private val stroke = Color(0xFF34343B)
private val coral = Color(0xFFFF4055)
private val coralDim = Color(0xFF49212A)
private val amber = Color(0xFFE6A16F)
private val ink = Color(0xFFF4F2F3)
private val muted = Color(0xFF99979F)
private val faint = Color(0xFF696770)
private val blockedHosts = setOf("doubleclick.net","googlesyndication.com","adservice.google.com","adnxs.com","taboola.com","outbrain.com","popads.net","popcash.net")
private data class TabState(val id:Int,var title:String="New tab",var url:String="",var web:WebView?=null,val isPrivate:Boolean=false,var preview:Bitmap?=null)
private data class Shortcut(val name:String,val url:String,val mark:String,val tint:Color)

class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  window.statusBarColor=android.graphics.Color.rgb(16,16,18)
  window.navigationBarColor=android.graphics.Color.rgb(16,16,18)
  setContent{BrowserApp()}
 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun BrowserApp(){
 val ctx=LocalContext.current
 val tabs=remember{mutableStateListOf(TabState(1))}
 var active by remember{mutableIntStateOf(1)}
 var nextId by remember{mutableIntStateOf(2)}
 var address by remember{mutableStateOf("")}
 var title by remember{mutableStateOf("Floorp")}
 var progress by remember{mutableIntStateOf(0)}
 var page by remember{mutableStateOf("home")}
 var menu by remember{mutableStateOf(false)}
 var privateMode by remember{mutableStateOf(false)}
 var adBlock by remember{mutableStateOf(true)}
 var night by remember{mutableStateOf(false)}
 var desktop by remember{mutableStateOf(false)}
 var findDialog by remember{mutableStateOf(false)}
 var clearDataDialog by remember{mutableStateOf(false)}
 var findText by remember{mutableStateOf("")}
 var historyItems by remember{mutableStateOf(listOf<String>())}
 var bookmarkItems by remember{mutableStateOf(listOf<String>())}
 val scope=rememberCoroutineScope()
 val current=tabs.firstOrNull{it.id==active}
 LaunchedEffect(Unit){
  val p=ctx.store.data.first()
  adBlock=p[booleanPreferencesKey("adblock")]?:true
  night=p[booleanPreferencesKey("night")]?:false
  desktop=p[booleanPreferencesKey("desktop")]?:false
  historyItems=p[stringPreferencesKey("history")]?.split("\\n")?.filter{it.contains("|")}?:emptyList()
  bookmarkItems=p[stringPreferencesKey("bookmarks")]?.split("\\n")?.filter{it.contains("|")}?:emptyList()
 }
 fun save(key:String,value:Boolean){scope.launch{ctx.store.edit{it[booleanPreferencesKey(key)]=value}}}
 fun persistTabs(){val encoded=tabs.filter{it.url.isNotBlank()&&!it.isPrivate}.joinToString("\n"){Uri.encode(it.url)+"|"+Uri.encode(it.title)};scope.launch{ctx.store.edit{it[stringPreferencesKey("open_tabs")]=encoded}}}
 fun recordVisit(url:String,pageTitle:String){
  if(url.isBlank()||url=="about:blank"||privateMode)return
  val entry=url+"|"+pageTitle.replace("|"," ")
  historyItems=(listOf(entry)+historyItems.filterNot{it.substringBefore("|")==url}).take(200)
  current?.let{it.url=url;it.title=pageTitle}
  persistTabs()
  scope.launch{ctx.store.edit{prefs->
   val old=prefs[stringPreferencesKey("history")]?.split("\n")?:emptyList()
   prefs[stringPreferencesKey("history")]=(listOf(entry)+old.filterNot{it.substringBefore("|")==url}).take(200).joinToString("\n")
  }}
 }
 fun addBookmark(){
  if(address.isBlank())return
  val entry=address+"|"+title
  bookmarkItems=listOf(entry)+bookmarkItems.filterNot{it.substringBefore("|")==address}
  scope.launch{ctx.store.edit{prefs->
   val old=prefs[stringPreferencesKey("bookmarks")]?.split("\n")?:emptyList()
   prefs[stringPreferencesKey("bookmarks")]=(listOf(entry)+old.filterNot{it.substringBefore("|")==address}).joinToString("\n")
  }}
 }
 fun newTab(isPrivate:Boolean=false){tabs.add(TabState(nextId++,isPrivate=isPrivate));active=tabs.last().id;privateMode=isPrivate;page="home";address="";persistTabs()}
 fun go(raw:String){
  val value=raw.trim()
  if(value.isEmpty())return
  val url=if(Regex("^(https?://)?([\\w-]+\\.)+[a-zA-Z]{2,}(:[0-9]+)?(/.*)?$").matches(value)){if(value.startsWith("http"))value else "https://"+value}else "https://www.google.com/search?q="+Uri.encode(value)
  address=url;page="web";current?.let{it.url=url;it.web?.loadUrl(url)}
 }
 fun closeTab(id:Int){
  tabs.firstOrNull{it.id==id}?.web?.apply{stopLoading();destroy()}
  tabs.removeAll{it.id==id}
  if(tabs.isEmpty())newTab() else if(active==id)active=tabs.last().id
  persistTabs()
 }
 BackHandler(page!="home"||menu||(current?.web?.canGoBack()==true)){
  when{menu->menu=false;page=="web"&&current?.web?.canGoBack()==true->current.web?.goBack();else->page="home"}
 }
 MaterialTheme(colorScheme=darkColorScheme(background=bg,surface=panel,primary=coral,onSurface=ink,onBackground=ink,secondary=amber,outline=stroke)){
  Box(Modifier.fillMaxSize().background(bg)){
   Column(Modifier.fillMaxSize()){
    if(page=="web") BrowserTop(title,address,progress,privateMode,{address=it},{go(address)},{page="home"},{current?.web?.reload()})
    else if(page!="home") PageHeader(
     when(page){"tabs"->"Your tabs";"settings"->"Settings";"history"->"History";"bookmarks"->"Bookmarks";else->"Downloads"},
     when(page){"tabs"->tabs.size.toString()+" tabs open";"settings"->"Make Floorp yours";else->"Your browser library"},
     {page="home"}
    )
    Box(Modifier.weight(1f).fillMaxWidth()){
     when(page){
      "home"->HomePage(privateMode,{go(it)},{go(it)},{page="tabs"},{page="settings"},{page="bookmarks"},{page="history"})
      "web"->current?.let{BrowserView(ctx,it,adBlock,night,desktop,{progress=it},{pageTitle->title=pageTitle;current?.title=pageTitle;persistTabs()},{url->address=url;current?.url=url;recordVisit(url,title)})}
      "tabs"->TabsPage(tabs,active,{id->active=id;privateMode=tabs.firstOrNull{it.id==id}?.isPrivate?:false;page=if(tabs.firstOrNull{it.id==id}?.url.isNullOrBlank())"home" else "web"},{closeTab(it)},{newTab();page="home"},{newTab(true);page="home"},{tabs.toList().forEach{it.web?.apply{stopLoading();destroy()}};tabs.clear();newTab();page="home";persistTabs()})
      "settings"->SettingsPage(adBlock,night,desktop,{adBlock=it;save("adblock",it)},{night=it;save("night",it)},{v->desktop=v;save("desktop",v);tabs.forEach{t->t.web?.settings?.userAgentString=if(v)desktopAgent() else WebSettings.getDefaultUserAgent(ctx)}},{clearDataDialog=true})
      "downloads"->DownloadsPage(ctx)
      "history"->SavedPagesPage(historyItems,Icons.Default.History,"No browsing history yet",{entry->go(entry.substringBefore("|"))},{entry->historyItems=historyItems.filterNot{it==entry};scope.launch{ctx.store.edit{prefs->prefs[stringPreferencesKey("history")]=historyItems.joinToString("\n")}}},{historyItems=emptyList();scope.launch{ctx.store.edit{it.remove(stringPreferencesKey("history"))}}})
      "bookmarks"->SavedPagesPage(bookmarkItems,Icons.Default.BookmarkBorder,"No bookmarks saved yet",{entry->go(entry.substringBefore("|"))},{entry->bookmarkItems=bookmarkItems.filterNot{it==entry};scope.launch{ctx.store.edit{prefs->prefs[stringPreferencesKey("bookmarks")]=bookmarkItems.joinToString("\n")}}},{bookmarkItems=emptyList();scope.launch{ctx.store.edit{it.remove(stringPreferencesKey("bookmarks"))}}})
     }
    }
    if(page=="home"||page=="web")BottomBar(page,tabs.size,{current?.web?.goBack()},{current?.web?.goForward()},{page="home"},{page="tabs"},{menu=true})
   }
   if(menu)ModalBottomSheet(onDismissRequest={menu=false},containerColor=panel,contentColor=ink,shape=RoundedCornerShape(topStart=28.dp,topEnd=28.dp),dragHandle={BottomSheetDefaults.DragHandle(color=faint)}){
    QuickMenu(adBlock,night,desktop,{adBlock=it;save("adblock",it)},{night=it;save("night",it)},{v->desktop=v;save("desktop",v);tabs.forEach{t->t.web?.settings?.userAgentString=if(v)desktopAgent() else WebSettings.getDefaultUserAgent(ctx)}},{action->
     menu=false
     when(action){
      "New tab"->newTab()
      "Private tab"->newTab(true)
      "Tabs"->page="tabs"
      "Settings"->page="settings"
      "History"->page="history"
      "Bookmarks"->page="bookmarks"
      "Downloads"->page="downloads"
      "Find in page"->findDialog=true
      "Bookmark this page"->addBookmark()
      "Save as PDF"->{val pm=ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager;current?.web?.createPrintDocumentAdapter("Floorp")?.let{pm.print("Floorp page",it,PrintAttributes.Builder().build())}}
      "Share"->{val i=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,address);ctx.startActivity(Intent.createChooser(i,"Share page"))}
     }
    })
   }
   if(findDialog)AlertDialog(onDismissRequest={findDialog=false},containerColor=panel,title={Text("Find in page")},text={OutlinedTextField(findText,{findText=it;current?.web?.findAllAsync(it)},label={Text("Search text")})},confirmButton={TextButton(onClick={current?.web?.clearMatches();findDialog=false}){Text("Done")}})
   if(clearDataDialog)AlertDialog(onDismissRequest={clearDataDialog=false},containerColor=panel,title={Text("Clear browsing data")},text={Text("Remove cookies, cached files, site storage and saved browsing history from this device?",color=muted)},confirmButton={TextButton(onClick={clearDataDialog=false;CookieManager.getInstance().removeAllCookies(null);CookieManager.getInstance().flush();WebStorage.getInstance().deleteAllData();tabs.forEach{it.web?.clearCache(true);it.web?.clearHistory();it.web?.clearFormData()};historyItems=emptyList();scope.launch{ctx.store.edit{it.remove(stringPreferencesKey("history"))}}}){Text("Clear data",color=coral)}},dismissButton={TextButton(onClick={clearDataDialog=false}){Text("Cancel",color=muted)}})
  }
 }
}

@Composable private fun HomePage(privateMode:Boolean,search:(String)->Unit,shortcut:(String)->Unit,tabs:()->Unit,settings:()->Unit,bookmarks:()->Unit,history:()->Unit){
 var query by remember{mutableStateOf("")}
 val ctx=LocalContext.current
 val links=listOf(Shortcut("Google","https://google.com","G",Color(0xFF8AB4F8)),Shortcut("YouTube","https://youtube.com","▶",Color(0xFFFF5555)),Shortcut("Wikipedia","https://wikipedia.org","W",ink),Shortcut("Reddit","https://reddit.com","r",Color(0xFFFF805A)),Shortcut("GitHub","https://github.com","⌘",ink))
 Box(Modifier.fillMaxSize()){
  Canvas(Modifier.fillMaxSize()){
   drawRect(bg)
   drawCircle(Brush.radialGradient(listOf(Color(0x332C3554),Color(0x182A243B),Color.Transparent),center=Offset(size.width*.50f,size.height*.22f),radius=size.width*.82f),radius=size.width*.82f,center=Offset(size.width*.50f,size.height*.22f))
   drawCircle(Brush.radialGradient(listOf(Color(0x222D1D36),Color.Transparent),center=Offset(size.width*.10f,size.height*.66f),radius=size.width*.58f),radius=size.width*.58f,center=Offset(size.width*.10f,size.height*.66f))
   for(i in 0..54){val x=((i*73+29)%997)/997f*size.width;val y=((i*137+41)%991)/991f*size.height;drawCircle(Color.White.copy(alpha=if(i%5==0).30f else .12f),radius=if(i%7==0)1.5f else .8f,center=Offset(x,y))}
  }
  LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=27.dp,bottom=118.dp)){
   item{
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
     Text("floorp",color=ink,fontSize=34.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-1.8).sp)
     Spacer(Modifier.height(4.dp))
     Text("A BETTER WAY TO BROWSE",color=faint,fontSize=8.sp,fontWeight=FontWeight.Bold,letterSpacing=2.2.sp)
     if(privateMode){Spacer(Modifier.height(13.dp));Row(Modifier.background(coralDim,RoundedCornerShape(30.dp)).padding(horizontal=12.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.VisibilityOff,null,tint=coral,modifier=Modifier.size(13.dp));Spacer(Modifier.width(6.dp));Text("PRIVATE SESSION",color=ink,fontSize=8.sp,letterSpacing=1.sp)}}
    }
    Spacer(Modifier.height(34.dp))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Section("SPEED DIAL");Spacer(Modifier.weight(1f));TextButton(onClick=tabs,contentPadding=PaddingValues(horizontal=5.dp)){Text("Manage",color=muted,fontSize=10.sp)}}
    Spacer(Modifier.height(10.dp))
   }
   items(links.chunked(3)){row->
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
     row.forEach{item->Column(Modifier.weight(1f).clickable{shortcut(item.url)}.padding(bottom=17.dp),horizontalAlignment=Alignment.CenterHorizontally){
      Box(Modifier.size(48.dp).background(Color(0xCC25252B),CircleShape).border(1.dp,Color.White.copy(alpha=.10f),CircleShape),contentAlignment=Alignment.Center){Text(item.mark,color=item.tint,fontSize=20.sp,fontWeight=FontWeight.Bold)}
      Spacer(Modifier.height(7.dp));Text(item.name,color=muted,fontSize=9.sp)
     }}
     if(row.size<3)Column(Modifier.weight(1f).padding(bottom=17.dp),horizontalAlignment=Alignment.CenterHorizontally){
      Box(Modifier.size(48.dp).background(Color(0x6625252B),CircleShape).border(1.dp,stroke,CircleShape).clickable{tabs()},contentAlignment=Alignment.Center){Icon(Icons.Default.Add,null,tint=coral,modifier=Modifier.size(20.dp))}
      Spacer(Modifier.height(7.dp));Text("Add",color=muted,fontSize=9.sp)
     }
     if(row.size==1)Spacer(Modifier.weight(1f))
    }
   }
   item{
    Spacer(Modifier.height(13.dp))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Section("YOUR SPACE");Spacer(Modifier.weight(1f));Text("PERSONAL LIBRARY",color=faint,fontSize=8.sp,letterSpacing=1.sp)}
    Spacer(Modifier.height(11.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
     MiniAction("Bookmarks",Icons.Default.BookmarkBorder,bookmarks,Modifier.weight(1f))
     MiniAction("History",Icons.Default.History,history,Modifier.weight(1f))
     MiniAction("Settings",Icons.Default.Tune,settings,Modifier.weight(1f))
    }
    Spacer(Modifier.height(25.dp))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Section("DISCOVER");Spacer(Modifier.weight(1f));Text("A little inspiration",color=faint,fontSize=9.sp)}
    Spacer(Modifier.height(11.dp))
    Column(Modifier.fillMaxWidth().background(Color(0xD91D1D25),RoundedCornerShape(20.dp)).border(1.dp,Color.White.copy(alpha=.09f),RoundedCornerShape(20.dp)).padding(17.dp)){
     Text("THE INTERNET  /  01",color=coral,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=1.1.sp)
     Spacer(Modifier.height(15.dp));Text("A quieter corner of the web.",color=ink,fontSize=20.sp,fontWeight=FontWeight.Medium,lineHeight=25.sp)
     Spacer(Modifier.height(7.dp));Text("Your browser, your pace. Pick up where curiosity takes you.",color=muted,fontSize=11.sp,lineHeight=17.sp)
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
     DiscoverCard("Privacy","Your space stays yours",Icons.Default.Shield,Modifier.weight(1f))
     DiscoverCard("Explore","Find something new",Icons.Default.Explore,Modifier.weight(1f))
    }
    Spacer(Modifier.height(18.dp));Text("FLOORP  ·  MADE FOR THE WAY YOU BROWSE",color=faint,fontSize=8.sp,letterSpacing=1.sp,modifier=Modifier.fillMaxWidth(),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
   }
  }
  Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=17.dp,vertical=13.dp).height(56.dp).background(Color(0xF126262C),RoundedCornerShape(19.dp)).border(1.dp,Color.White.copy(alpha=.12f),RoundedCornerShape(19.dp)).padding(start=15.dp,end=5.dp),verticalAlignment=Alignment.CenterVertically){
   Icon(Icons.Default.Search,null,tint=coral,modifier=Modifier.size(20.dp));Spacer(Modifier.width(11.dp))
   Box(Modifier.weight(1f)){if(query.isBlank())Text("Search or enter address",color=muted,fontSize=12.sp);BasicTextField(query,{query=it},singleLine=true,textStyle=androidx.compose.ui.text.TextStyle(color=ink,fontSize=12.sp),modifier=Modifier.fillMaxWidth())}
   IconButton(onClick={runCatching{ctx.startActivity(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))}},modifier=Modifier.size(39.dp)){Icon(Icons.Default.Mic,null,tint=muted,modifier=Modifier.size(19.dp))}
   IconButton(onClick={search(query)},modifier=Modifier.size(39.dp)){Icon(Icons.Default.ArrowForward,null,tint=coral)}
  }
 }
}

@Composable private fun BrowserTop(title:String,address:String,progress:Int,isPrivate:Boolean,onAddress:(String)->Unit,go:()->Unit,home:()->Unit,refresh:()->Unit){
 Column(Modifier.fillMaxWidth().background(bg).padding(horizontal=14.dp,vertical=8.dp)){
  Row(Modifier.fillMaxWidth().height(36.dp),verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=home,modifier=Modifier.size(35.dp)){Icon(Icons.Default.Home,null,tint=muted)}
   Spacer(Modifier.width(7.dp));Column(Modifier.weight(1f)){
    Text(title.ifBlank{"New tab"},color=ink,fontSize=12.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
    Text(if(isPrivate)"PRIVATE BROWSING" else "FLOORP BROWSER",color=if(isPrivate)coral else faint,fontSize=8.sp,letterSpacing=1.sp)
   }
   IconButton(onClick=refresh,modifier=Modifier.size(35.dp)){Icon(Icons.Default.Refresh,null,tint=muted,modifier=Modifier.size(19.dp))}
  }
  Spacer(Modifier.height(7.dp))
  Row(Modifier.fillMaxWidth().height(47.dp).background(surface,RoundedCornerShape(15.dp)).border(1.dp,stroke,RoundedCornerShape(15.dp)).padding(start=12.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically){
   Icon(Icons.Default.Lock,null,tint=if(address.startsWith("https"))Color(0xFF78C69B) else muted,modifier=Modifier.size(15.dp));Spacer(Modifier.width(8.dp))
   Box(Modifier.weight(1f)){if(address.isBlank())Text("Search or enter address",color=muted,fontSize=11.sp);BasicTextField(address,onAddress,singleLine=true,textStyle=androidx.compose.ui.text.TextStyle(color=ink,fontSize=11.sp),modifier=Modifier.fillMaxWidth())}
   IconButton(onClick=go,modifier=Modifier.size(35.dp)){Icon(Icons.Default.ArrowForward,null,tint=coral)}
  }
  if(progress in 1..99){Spacer(Modifier.height(6.dp));LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth().height(2.dp),color=coral,trackColor=surface)}
 }
}

@Composable private fun BottomBar(page:String,count:Int,back:()->Unit,forward:()->Unit,home:()->Unit,tabs:()->Unit,menu:()->Unit){
 Row(Modifier.fillMaxWidth().height(66.dp).background(panel).border(.5.dp,stroke),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
  BottomItem(Icons.Default.ArrowBack,"Back",false,back)
  BottomItem(Icons.Default.ArrowForward,"Forward",false,forward)
  BottomItem(Icons.Default.Home,"Home",page=="home",home)
  Box{BottomItem(Icons.Default.Tab,"Tabs",page=="tabs",tabs);Box(Modifier.align(Alignment.TopEnd).padding(top=4.dp,end=7.dp).size(15.dp).background(coral,CircleShape),contentAlignment=Alignment.Center){Text(count.toString(),color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold)}}
  BottomItem(Icons.Default.MoreHoriz,"Menu",false,menu)
 }
}
@Composable private fun BottomItem(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String,selected:Boolean,click:()->Unit){
 Column(Modifier.width(62.dp).fillMaxHeight().clickable{click()}.padding(top=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
  Icon(icon,null,tint=if(selected)coral else muted,modifier=Modifier.size(20.dp));Spacer(Modifier.height(3.dp));Text(label,color=if(selected)ink else faint,fontSize=9.sp)
 }
}

@Composable private fun QuickMenu(ad:Boolean,night:Boolean,desktop:Boolean,onAd:(Boolean)->Unit,onNight:(Boolean)->Unit,onDesktop:(Boolean)->Unit,onAction:(String)->Unit){
 Column(Modifier.fillMaxWidth().padding(horizontal=19.dp).padding(bottom=23.dp)){
  Text("Quick controls",color=ink,fontSize=20.sp,fontWeight=FontWeight.SemiBold);Text("Your browser at a glance",color=muted,fontSize=10.sp)
  Spacer(Modifier.height(16.dp));Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
   QuickToggle("Ad block",Icons.Default.Shield,ad,onAd,Modifier.weight(1f));QuickToggle("Night",Icons.Default.DarkMode,night,onNight,Modifier.weight(1f));QuickToggle("Desktop",Icons.Default.DesktopWindows,desktop,onDesktop,Modifier.weight(1f))
  }
  Spacer(Modifier.height(20.dp));Section("BROWSER")
  val items=listOf("Bookmark this page" to Icons.Default.BookmarkAdd,"New tab" to Icons.Default.Add,"Private tab" to Icons.Default.VisibilityOff,"Tabs" to Icons.Default.Tab,"Bookmarks" to Icons.Default.BookmarkBorder,"History" to Icons.Default.History,"Downloads" to Icons.Default.Download,"Find in page" to Icons.Default.FindInPage,"Save as PDF" to Icons.Default.PictureAsPdf,"Share" to Icons.Default.Share,"Settings" to Icons.Default.Settings)
  items.chunked(2).forEach{row->row.forEach{(name,icon)->
   Row(Modifier.fillMaxWidth().clickable{onAction(name)}.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
    Box(Modifier.size(37.dp).background(surface,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=if(name=="Private tab")coral else amber,modifier=Modifier.size(18.dp))}
    Spacer(Modifier.width(12.dp));Text(name,color=ink,fontSize=12.sp,modifier=Modifier.weight(1f));Icon(Icons.Default.ChevronRight,null,tint=faint,modifier=Modifier.size(17.dp))
   }
  }}
 }
}
@Composable private fun TabsPage(tabs:List<TabState>,active:Int,select:(Int)->Unit,close:(Int)->Unit,new:()->Unit,privateTab:()->Unit,closeAll:()->Unit){
 var query by remember{mutableStateOf("")}
 var filter by remember{mutableStateOf("All")}
 LaunchedEffect(Unit){
  tabs.forEach{tab->
   val view=tab.web
   if(view!=null&&view.width>0&&view.height>0){
    runCatching{
     val scale=minOf(1f,480f/view.width.toFloat(),300f/view.height.toFloat())
     val width=(view.width*scale).toInt().coerceAtLeast(1)
     val height=(view.height*scale).toInt().coerceAtLeast(1)
     val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.RGB_565)
     val canvas=android.graphics.Canvas(bitmap)
     canvas.scale(scale,scale)
     view.draw(canvas)
     tab.preview?.takeUnless{it.isRecycled}?.recycle()
     tab.preview=bitmap
    }
   }
  }
 }
 val visible=tabs.filter{tab->(filter=="All"||(filter=="Private"&&tab.isPrivate)||(filter=="Normal"&&!tab.isPrivate))&&(query.isBlank()||tab.title.contains(query,true)||tab.url.contains(query,true))}
 Column(Modifier.fillMaxSize().padding(horizontal=18.dp)){
  Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
   Button(onClick=new,modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=coral),shape=RoundedCornerShape(13.dp)){Icon(Icons.Default.Add,null);Spacer(Modifier.width(5.dp));Text("New tab")}
   OutlinedButton(onClick=privateTab,modifier=Modifier.weight(1f),shape=RoundedCornerShape(13.dp),border=BorderStroke(1.dp,stroke)){Icon(Icons.Default.VisibilityOff,null,tint=coral);Spacer(Modifier.width(5.dp));Text("Private",color=ink)}
  }
  Spacer(Modifier.height(15.dp))
  OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search open tabs",color=muted,fontSize=12.sp)},leadingIcon={Icon(Icons.Default.Search,null,tint=muted)},trailingIcon={if(query.isNotEmpty())IconButton(onClick={query=""}){Icon(Icons.Default.Close,null,tint=muted)}},shape=RoundedCornerShape(14.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=coral,unfocusedBorderColor=stroke,focusedTextColor=ink,unfocusedTextColor=ink,cursorColor=coral))
  Spacer(Modifier.height(12.dp))
  Row(verticalAlignment=Alignment.CenterVertically){
   Row(horizontalArrangement=Arrangement.spacedBy(6.dp),modifier=Modifier.weight(1f)){listOf("All","Normal","Private").forEach{choice->val selected=filter==choice;TextButton(onClick={filter=choice},contentPadding=PaddingValues(horizontal=9.dp,vertical=3.dp),colors=ButtonDefaults.textButtonColors(contentColor=if(selected)coral else muted)){Text(choice,fontSize=10.sp,fontWeight=if(selected)FontWeight.Bold else FontWeight.Normal)}}}
   TextButton(onClick=closeAll,contentPadding=PaddingValues(horizontal=5.dp)){Text("Close all",color=coral,fontSize=10.sp)}
  }
  Row(verticalAlignment=Alignment.CenterVertically){Section("OPEN TABS");Spacer(Modifier.weight(1f));Text("${visible.size} of ${tabs.size}",color=faint,fontSize=10.sp)}
  Spacer(Modifier.height(10.dp))
  if(visible.isEmpty()){
   Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Default.Tab,null,tint=faint,modifier=Modifier.size(30.dp));Spacer(Modifier.height(9.dp));Text(if(tabs.isEmpty())"No tabs open" else "No matching tabs",color=muted,fontSize=12.sp)}}
  }else{
   LazyColumn(verticalArrangement=Arrangement.spacedBy(11.dp),contentPadding=PaddingValues(bottom=25.dp)){
    items(visible.chunked(2)){row->Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
     row.forEach{tab->Column(Modifier.weight(1f).background(if(tab.id==active)raised else panel,RoundedCornerShape(17.dp)).border(1.dp,if(tab.id==active)coral.copy(alpha=.55f) else stroke,RoundedCornerShape(17.dp)).clickable{select(tab.id)}.padding(12.dp)){
      Box(Modifier.fillMaxWidth().height(104.dp).background(if(tab.isPrivate)Color(0xFF211B27) else Color(0xFF15171D),RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center){
       val preview=tab.preview
       if(preview!=null&&!preview.isRecycled){
        Image(bitmap=preview.asImageBitmap(),contentDescription="Tab preview",modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
       }else{
        Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(if(tab.isPrivate)Icons.Default.VisibilityOff else Icons.Default.Language,null,tint=if(tab.isPrivate)coral else amber,modifier=Modifier.size(23.dp));Spacer(Modifier.height(5.dp));Text(if(tab.url.isBlank())"FLOORP START PAGE" else (Uri.parse(tab.url).host?:tab.url),color=muted,fontSize=8.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
       }
       Box(Modifier.align(Alignment.TopEnd).padding(5.dp).background(Color(0xCC17171B),RoundedCornerShape(7.dp)).padding(horizontal=6.dp,vertical=3.dp)){Text(if(tab.isPrivate)"PRIVATE" else "TAB",color=if(tab.isPrivate)coral else ink,fontSize=7.sp,fontWeight=FontWeight.Bold)}
       IconButton(onClick={close(tab.id)},modifier=Modifier.align(Alignment.TopEnd).padding(top=26.dp).size(28.dp)){Icon(Icons.Default.Close,null,tint=ink,modifier=Modifier.size(15.dp))}
      }
      Spacer(Modifier.height(11.dp));Text(tab.title,color=ink,fontSize=12.sp,fontWeight=FontWeight.SemiBold,maxLines=2,minLines=2,overflow=TextOverflow.Ellipsis);Spacer(Modifier.height(5.dp));Text(if(tab.isPrivate)"Private tab" else tab.url.ifBlank{"Start page"},color=muted,fontSize=9.sp,maxLines=1,overflow=TextOverflow.Ellipsis);Spacer(Modifier.height(9.dp));Text(if(tab.id==active)"ACTIVE" else "TAP TO SWITCH",color=if(tab.id==active)coral else faint,fontSize=8.sp,letterSpacing=1.sp)
     }}
     if(row.size==1)Spacer(Modifier.weight(1f))
    }}
   }
  }
 }
}
@Composable private fun SettingsPage(ad:Boolean,night:Boolean,desktop:Boolean,onAd:(Boolean)->Unit,onNight:(Boolean)->Unit,onDesktop:(Boolean)->Unit,onClearData:()->Unit){
 LazyColumn(Modifier.fillMaxSize().padding(horizontal=18.dp),contentPadding=PaddingValues(bottom=28.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
  item{SettingsGroup("BROWSING"){
   SettingSwitch("Ad blocking","Block known advertising and tracking hosts",Icons.Default.Shield,ad,onAd)
   SettingSwitch("Night browsing","Use darker surfaces while browsing",Icons.Default.DarkMode,night,onNight)
   SettingSwitch("Desktop site","Request desktop versions of websites",Icons.Default.DesktopWindows,desktop,onDesktop)
  }}
  item{SettingsGroup("APPEARANCE"){
   SettingRow("Theme","Dark graphite",Icons.Default.Palette);SettingRow("Accent color","Floorp coral",Icons.Default.ColorLens);SettingRow("Toolbar position","Bottom navigation",Icons.Default.ViewCarousel);SettingRow("Home page","Speed dial and Discover",Icons.Default.Home)
  }}
  item{SettingsGroup("PRIVACY & SECURITY"){
   SettingRow("Clear browsing data","History, cookies and cached files",Icons.Default.Delete,onClearData);SettingRow("Site permissions","Camera, location and notifications",Icons.Default.Security);SettingRow("Safe browsing","Android WebView protection",Icons.Default.Lock)
  }}
  item{SettingsGroup("DOWNLOADS & DATA"){SettingRow("Download location","Public Downloads folder",Icons.Default.Download);SettingRow("Data saver","Reduce unnecessary page loading",Icons.Default.DataUsage)}}
  item{SettingsGroup("ABOUT FLOORP"){SettingRow("Floorp Browser","Version 1.0.0 · Android",Icons.Default.Info)}}
 }
}
@Composable private fun SettingsGroup(title:String,content:@Composable ColumnScope.()->Unit){
 Column{Text(title,color=amber,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.2.sp,modifier=Modifier.padding(start=4.dp,bottom=8.dp));Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(17.dp)).border(1.dp,stroke,RoundedCornerShape(17.dp)).padding(horizontal=13.dp),content=content)}
}
@Composable private fun SettingSwitch(title:String,subtitle:String,icon:androidx.compose.ui.graphics.vector.ImageVector,value:Boolean,onChange:(Boolean)->Unit){
 Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
  Box(Modifier.size(35.dp).background(surface,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=amber,modifier=Modifier.size(18.dp))}
  Spacer(Modifier.width(10.dp));Column(Modifier.weight(1f)){Text(title,color=ink,fontSize=12.sp,fontWeight=FontWeight.Medium);Text(subtitle,color=muted,fontSize=9.sp)}
  Switch(value,onChange,colors=SwitchDefaults.colors(checkedTrackColor=coral,checkedThumbColor=Color.White))
 }
}
@Composable private fun SettingRow(title:String,subtitle:String,icon:androidx.compose.ui.graphics.vector.ImageVector,onClick:(()->Unit)?=null){
 Row(Modifier.fillMaxWidth().then(if(onClick!=null)Modifier.clickable{onClick()} else Modifier).padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
  Box(Modifier.size(35.dp).background(surface,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=amber,modifier=Modifier.size(18.dp))}
  Spacer(Modifier.width(10.dp));Column(Modifier.weight(1f)){Text(title,color=ink,fontSize=12.sp,fontWeight=FontWeight.Medium);Text(subtitle,color=muted,fontSize=9.sp)}
  Icon(Icons.Default.ChevronRight,null,tint=faint,modifier=Modifier.size(17.dp))
 }
}
@Composable private fun PageHeader(title:String,subtitle:String,back:()->Unit){
 Row(Modifier.fillMaxWidth().background(bg).padding(horizontal=13.dp,vertical=11.dp),verticalAlignment=Alignment.CenterVertically){
  IconButton(onClick=back,modifier=Modifier.size(39.dp)){Icon(Icons.Default.ArrowBack,null,tint=ink)}
  Spacer(Modifier.width(6.dp));Column{Text(title,color=ink,fontSize=21.sp,fontWeight=FontWeight.SemiBold);Text(subtitle,color=muted,fontSize=10.sp)}
 }
}
private data class DownloadEntry(val id:Long,val title:String,val status:Int,val total:Long,val downloaded:Long,val localUri:String?)

@Composable private fun DownloadsPage(ctx:Context){
 var entries by remember{mutableStateOf(emptyList<DownloadEntry>())}
 var loading by remember{mutableStateOf(false)}
 val manager=remember{ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager}
 fun refresh(){
  loading=true
  val result=runCatching{
   manager.query(DownloadManager.Query()).use{cursor->
    val rows=mutableListOf<DownloadEntry>()
    val idCol=cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
    val titleCol=cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
    val statusCol=cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
    val totalCol=cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
    val doneCol=cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
    val uriCol=cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
    while(cursor.moveToNext()){
     rows.add(DownloadEntry(cursor.getLong(idCol),cursor.getString(titleCol)?: "Downloaded file",cursor.getInt(statusCol),cursor.getLong(totalCol),cursor.getLong(doneCol),if(uriCol>=0)cursor.getString(uriCol) else null))
    }
    rows.sortedByDescending{it.id}
   }
  }.getOrDefault(emptyList())
  entries=result
  loading=false
 }
 LaunchedEffect(Unit){refresh()}
 Column(Modifier.fillMaxSize().padding(horizontal=17.dp)){
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f)){Text("Downloads",color=ink,fontSize=19.sp,fontWeight=FontWeight.SemiBold);Text("${entries.size} files on this device",color=muted,fontSize=10.sp)}
   IconButton(onClick={refresh()}){Icon(Icons.Default.Refresh,null,tint=coral)}
   IconButton(onClick={runCatching{ctx.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))}.isSuccess.let{}}){Icon(Icons.Default.OpenInNew,null,tint=muted)}
  }
  Spacer(Modifier.height(10.dp))
  if(entries.isEmpty()){
   Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Default.Download,null,tint=faint,modifier=Modifier.size(38.dp));Spacer(Modifier.height(12.dp));Text(if(loading)"Loading downloads…" else "No downloads yet",color=muted,fontSize=12.sp);Spacer(Modifier.height(5.dp));Text("Files you download from websites appear here.",color=faint,fontSize=10.sp)}}
  }else{
   LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(bottom=24.dp)){
    items(entries){entry->
     val complete=entry.status==DownloadManager.STATUS_SUCCESSFUL
     val failed=entry.status==DownloadManager.STATUS_FAILED
     val status=when(entry.status){DownloadManager.STATUS_SUCCESSFUL->"Completed";DownloadManager.STATUS_FAILED->"Failed";DownloadManager.STATUS_PAUSED->"Paused";DownloadManager.STATUS_PENDING->"Waiting";else->"Downloading"}
     Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(15.dp)).border(1.dp,stroke,RoundedCornerShape(15.dp)).padding(13.dp)){
      Row(verticalAlignment=Alignment.CenterVertically){
       Box(Modifier.size(39.dp).background(surface,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){Icon(Icons.Default.InsertDriveFile,null,tint=if(complete)Color(0xFF78C69B) else if(failed)coral else amber,modifier=Modifier.size(20.dp))}
       Spacer(Modifier.width(11.dp))
       Column(Modifier.weight(1f)){
        Text(entry.title,color=ink,fontSize=11.sp,fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
        Text(status+" · "+formatDownloadBytes(entry.downloaded)+(if(entry.total>0) " / "+formatDownloadBytes(entry.total) else ""),color=muted,fontSize=9.sp)
       }
       IconButton(onClick={manager.remove(entry.id);refresh()},modifier=Modifier.size(35.dp)){Icon(Icons.Default.DeleteOutline,null,tint=muted,modifier=Modifier.size(18.dp))}
      }
      if(!complete&&!failed&&entry.total>0){Spacer(Modifier.height(9.dp));LinearProgressIndicator(progress={entry.downloaded.toFloat()/entry.total.toFloat()},modifier=Modifier.fillMaxWidth().height(3.dp),color=coral,trackColor=surface)}
      if(complete){Spacer(Modifier.height(8.dp));TextButton(onClick={
       val uri=manager.getUriForDownloadedFile(entry.id)
       if(uri!=null)runCatching{ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,manager.getMimeTypeForDownloadedFile(entry.id)?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}
      },contentPadding=PaddingValues(horizontal=4.dp,vertical=2.dp)){Text("Open file",color=coral,fontSize=10.sp)}}
     }
    }
   }
  }
 }
}
private fun formatDownloadBytes(bytes:Long):String{
 if(bytes<0)return "Unknown size"
 if(bytes<1024)return "${bytes} B"
 val kb=bytes/1024.0
 if(kb<1024)return String.format(Locale.ROOT,"%.1f KB",kb)
 val mb=kb/1024.0
 if(mb<1024)return String.format(Locale.ROOT,"%.1f MB",mb)
 return String.format(Locale.ROOT,"%.2f GB",mb/1024.0)
}

@Composable private fun SavedPagesPage(entries:List<String>,icon:androidx.compose.ui.graphics.vector.ImageVector,empty:String,open:(String)->Unit,remove:(String)->Unit,clear:()->Unit){
 var query by remember{mutableStateOf("")}
 val filtered=entries.filter{entry->
  val parts=entry.split("|",limit=2)
  query.isBlank()||parts[0].contains(query,true)||parts.getOrElse(1){""}.contains(query,true)
 }
 Column(Modifier.fillMaxSize().padding(horizontal=17.dp)){
  if(entries.isNotEmpty()){
   OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search saved pages",color=muted,fontSize=12.sp)},leadingIcon={Icon(Icons.Default.Search,null,tint=muted)},trailingIcon={if(query.isNotEmpty())IconButton(onClick={query=""}){Icon(Icons.Default.Close,null,tint=muted)}},shape=RoundedCornerShape(14.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=coral,unfocusedBorderColor=stroke,focusedTextColor=ink,unfocusedTextColor=ink,cursorColor=coral))
   Spacer(Modifier.height(8.dp))
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    Text("${filtered.size} of ${entries.size} items",color=muted,fontSize=10.sp,modifier=Modifier.weight(1f))
    TextButton(onClick=clear,contentPadding=PaddingValues(horizontal=5.dp)){Text("Clear all",color=coral,fontSize=10.sp)}
   }
  }
  if(filtered.isEmpty()){
   Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
    Column(horizontalAlignment=Alignment.CenterHorizontally){
     Icon(icon,null,tint=faint,modifier=Modifier.size(34.dp))
     Spacer(Modifier.height(10.dp))
     Text(if(entries.isEmpty())empty else "No matching pages",color=muted,fontSize=12.sp)
    }
   }
  }else{
   LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(bottom=24.dp)){
    items(filtered){entry->
     val parts=entry.split("|",limit=2)
     Row(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(14.dp)).border(1.dp,stroke,RoundedCornerShape(14.dp)).padding(start=13.dp,end=5.dp,top=7.dp,bottom=7.dp),verticalAlignment=Alignment.CenterVertically){
      Row(Modifier.weight(1f).clickable{open(entry)}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
       Icon(icon,null,tint=amber,modifier=Modifier.size(21.dp))
       Spacer(Modifier.width(12.dp))
       Column(Modifier.weight(1f)){
        Text(parts.getOrElse(1){parts[0]},color=ink,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(parts[0],color=muted,fontSize=9.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
       }
      }
      IconButton(onClick={remove(entry)},modifier=Modifier.size(38.dp)){Icon(Icons.Default.DeleteOutline,null,tint=muted,modifier=Modifier.size(18.dp))}
     }
    }
   }
  }
 }
}
@Composable private fun EmptyPage(message:String,icon:androidx.compose.ui.graphics.vector.ImageVector,action:(()->Unit)?=null){
 Column(Modifier.fillMaxSize().padding(26.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
  Box(Modifier.size(74.dp).background(surface,CircleShape),contentAlignment=Alignment.Center){Icon(icon,null,tint=coral,modifier=Modifier.size(32.dp))}
  Spacer(Modifier.height(17.dp));Text(message,color=muted,fontSize=12.sp)
  if(action!=null){Spacer(Modifier.height(12.dp));TextButton(onClick=action){Text("Open downloads",color=coral)}}
 }
}
@Composable private fun Section(text:String){Text(text,color=muted,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.35.sp)}
@Composable private fun MiniAction(name:String,icon:androidx.compose.ui.graphics.vector.ImageVector,click:()->Unit,modifier:Modifier=Modifier){
 Column(modifier.background(panel,RoundedCornerShape(14.dp)).border(1.dp,stroke,RoundedCornerShape(14.dp)).clickable{click()}.padding(vertical=13.dp),horizontalAlignment=Alignment.CenterHorizontally){Icon(icon,null,tint=coral,modifier=Modifier.size(19.dp));Spacer(Modifier.height(6.dp));Text(name,color=muted,fontSize=10.sp)}
}
@Composable private fun DiscoverCard(title:String,subtitle:String,icon:androidx.compose.ui.graphics.vector.ImageVector,modifier:Modifier=Modifier){
 Column(modifier.background(panel,RoundedCornerShape(16.dp)).border(1.dp,stroke,RoundedCornerShape(16.dp)).padding(12.dp)){Icon(icon,null,tint=amber,modifier=Modifier.size(19.dp));Spacer(Modifier.height(11.dp));Text(title,color=ink,fontSize=12.sp,fontWeight=FontWeight.SemiBold);Spacer(Modifier.height(3.dp));Text(subtitle,color=muted,fontSize=9.sp)}
}
@Composable private fun QuickToggle(name:String,icon:androidx.compose.ui.graphics.vector.ImageVector,value:Boolean,onChange:(Boolean)->Unit,modifier:Modifier=Modifier){
 Column(modifier.background(if(value)coralDim else surface,RoundedCornerShape(14.dp)).border(1.dp,if(value)coral.copy(alpha=.5f) else stroke,RoundedCornerShape(14.dp)).clickable{onChange(!value)}.padding(vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally){
  Icon(icon,null,tint=if(value)coral else muted,modifier=Modifier.size(19.dp));Spacer(Modifier.height(6.dp));Text(name,color=ink,fontSize=10.sp);Text(if(value)"ON" else "OFF",color=if(value)coral else faint,fontSize=8.sp,letterSpacing=1.sp)
 }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable private fun BrowserView(ctx:Context,tab:TabState,block:Boolean,night:Boolean,desktop:Boolean,onProgress:(Int)->Unit,onTitle:(String)->Unit,onUrl:(String)->Unit){
 AndroidView(factory={
  (tab.web?:WebView(ctx).apply{
   layoutParams=ViewGroup.LayoutParams(-1,-1);setBackgroundColor(android.graphics.Color.rgb(16,16,18))
   settings.javaScriptEnabled=true;settings.domStorageEnabled=true;settings.loadsImagesAutomatically=true;settings.useWideViewPort=true;settings.loadWithOverviewMode=true;settings.mixedContentMode=WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
   settings.userAgentString=if(desktop)desktopAgent() else WebSettings.getDefaultUserAgent(ctx)
   if(WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK))WebSettingsCompat.setForceDark(settings,if(night)WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF)
   webViewClient=object:WebViewClient(){
    override fun onPageStarted(v:WebView?,url:String?,favicon:Bitmap?){url?.let(onUrl);onProgress(5)}
    override fun onPageFinished(v:WebView?,url:String?){onProgress(100);v?.title?.let(onTitle);url?.let(onUrl)}
    override fun onReceivedError(v:WebView?,r:WebResourceRequest?,e:WebResourceError?){if(r?.isForMainFrame==true)onProgress(0)}
    override fun shouldInterceptRequest(v:WebView?,r:WebResourceRequest?):WebResourceResponse?{
     val host=r?.url?.host?.lowercase(Locale.ROOT)?:return null
     if(block&&blockedHosts.any{host==it||host.endsWith("."+it)})return WebResourceResponse("text/plain","utf-8",403,"Blocked",emptyMap(),java.io.ByteArrayInputStream(ByteArray(0)))
     return super.shouldInterceptRequest(v,r)
    }
   }
   webChromeClient=object:WebChromeClient(){override fun onProgressChanged(v:WebView?,p:Int){onProgress(p)};override fun onReceivedTitle(v:WebView?,t:String?){t?.let(onTitle)}}
   setDownloadListener{url,ua,disposition,mime,_->
    val req=DownloadManager.Request(Uri.parse(url)).setMimeType(mime).addRequestHeader("User-Agent",ua).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,URLUtil.guessFileName(url,disposition,mime))
    (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
   }
   tab.web=this;if(tab.url.isNotBlank())loadUrl(tab.url)
  }).also{tab.web=it}
 },update={v->v.settings.userAgentString=if(desktop)desktopAgent() else WebSettings.getDefaultUserAgent(ctx);if(WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK))WebSettingsCompat.setForceDark(v.settings,if(night)WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF);v.setBackgroundColor(if(night)android.graphics.Color.rgb(12,12,14) else android.graphics.Color.rgb(16,16,18))},modifier=Modifier.fillMaxSize())
}
private fun desktopAgent()="Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
