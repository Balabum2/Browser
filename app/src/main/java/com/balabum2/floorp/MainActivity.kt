package com.balabum2.floorp

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

private val Context.store by preferencesDataStore("floorp_settings")
private val bg = Color(0xFF121214)
private val surface = Color(0xFF202024)
private val elevated = Color(0xFF29292E)
private val coral = Color(0xFFFF3448)
private val amber = Color(0xFFE08055)
private val ink = Color(0xFFF5F5F7)
private val muted = Color(0xFF9E9EA4)
private val blockedHosts = setOf("doubleclick.net","googlesyndication.com","adservice.google.com","adnxs.com","taboola.com","outbrain.com")
private data class TabState(val id:Int,var title:String="New tab",var url:String="",var web:WebView?=null)

class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=android.graphics.Color.rgb(18,18,20);window.navigationBarColor=android.graphics.Color.rgb(18,18,20);setContent{BrowserApp()}}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun BrowserApp(){
 val ctx= LocalContext.current
 val tabs= remember{ mutableStateListOf(TabState(1)) }
 var active by remember{mutableIntStateOf(1)}
 var next by remember{mutableIntStateOf(2)}
 var address by remember{mutableStateOf("")}
 var pageTitle by remember{mutableStateOf("Floorp")}
 var progress by remember{mutableIntStateOf(0)}
 var home by remember{mutableStateOf(true)}
 var tabPage by remember{mutableStateOf(false)}
 var settingsPage by remember{mutableStateOf(false)}
 var menu by remember{mutableStateOf(false)}
 var privateMode by remember{mutableStateOf(false)}
 var adBlock by remember{mutableStateOf(true)}
 var night by remember{mutableStateOf(false)}
 var desktop by remember{mutableStateOf(false)}
 var findDialog by remember{mutableStateOf(false)}
 val scope= rememberCoroutineScope()
 val current=tabs.firstOrNull{it.id==active}
 LaunchedEffect(Unit){val p=ctx.store.data.first();adBlock=p[booleanPreferencesKey("adblock")]?:true;night=p[booleanPreferencesKey("night")]?:false}
 fun save(k:String,v:Boolean){scope.launch{ctx.store.edit{it[booleanPreferencesKey(k)]=v}}}
 fun openTab(isPrivate:Boolean=false){tabs.add(TabState(next++));active=tabs.last().id;privateMode=isPrivate;home=true;tabPage=false;address=""}
 fun navigate(raw:String){
  val s=raw.trim();if(s.isEmpty())return
  val url=if(Regex("^(https?://)?([\\w-]+\\.)+[a-zA-Z]{2,}(:[0-9]+)?(/.*)?$").matches(s)) {if(s.startsWith("http"))s else "https://"+s} else "https://www.google.com/search?q="+Uri.encode(s)
  address=url;home=false;current?.let{it.url=url;it.web?.loadUrl(url)}
 }
 BackHandler(tabPage||settingsPage||menu||(current?.web?.canGoBack()==true)){
  when{settingsPage->settingsPage=false;menu->menu=false;tabPage->tabPage=false;else->current?.web?.goBack()}
 }
 MaterialTheme(colorScheme=darkColorScheme(background=bg,surface=surface,primary=coral,onSurface=ink)){
  Column(Modifier.fillMaxSize().background(bg)){
   Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
    Text("◉",color=coral,fontSize=24.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.width(10.dp))
    Text(if(home)"Floorp" else pageTitle,color=ink,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
    IconButton(onClick={openTab()}){Icon(Icons.Default.Add,null,tint=ink)}
    TextButton(onClick={tabPage=true}){Text(tabs.size.toString(),color=ink)}
   }
   if(progress in 1..99&&!home)LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth().height(2.dp),color=coral,trackColor=surface)
   Box(Modifier.weight(1f).fillMaxWidth()){
    when{
     settingsPage->SettingsPage(adBlock,night,desktop,{settingsPage=false},{adBlock=it;save("adblock",it)},{night=it;save("night",it)},{desktop=it;tabs.forEach{t->t.web?.settings?.userAgentString=if(it)desktopAgent() else WebSettings.getDefaultUserAgent(ctx)}})
     tabPage->TabsPage(tabs,active,{active=it;tabPage=false;home=tabs.first{t->t.id==it}.url.isBlank()},{id->tabs.firstOrNull{it.id==id}?.web?.destroy();tabs.removeAll{it.id==id};if(tabs.isEmpty())openTab();if(active==id)active=tabs.first().id},{openTab()},{openTab(true)})
     home->HomePage({navigate(it)})
     current!=null->BrowserView(ctx,current,adBlock,night,desktop,{progress=it},{pageTitle=it},{address=it})
    }
   }
   if(!settingsPage&&!tabPage){
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=7.dp).height(48.dp).background(surface,RoundedCornerShape(26.dp)).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
     Icon(Icons.Default.Search,null,tint=muted);Spacer(Modifier.width(8.dp))
     BasicTextField(address,{address=it},Modifier.weight(1f),singleLine=true,textStyle=androidx.compose.ui.text.TextStyle(color=ink,fontSize=14.sp),decorationBox={inner->if(address.isBlank())Text("Search or enter address",color=muted);inner()})
     IconButton(onClick={navigate(address)}){Icon(Icons.Default.ArrowForward,null,tint=coral)}
    }
   }
   Row(Modifier.fillMaxWidth().height(56.dp).background(Color(0xFF19191C)),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
    BottomAction(Icons.Default.ArrowBack,"Back"){current?.web?.goBack()}
    BottomAction(Icons.Default.ArrowForward,"Forward"){current?.web?.goForward()}
    BottomAction(Icons.Default.Home,"Home"){home=true;settingsPage=false;tabPage=false}
    BottomAction(Icons.Default.Tab,"Tabs"){tabPage=true}
    BottomAction(Icons.Default.MoreHoriz,"Menu"){menu=true}
   }
  }
  if(menu)ModalBottomSheet(onDismissRequest={menu=false},containerColor=surface,shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp)){
   Column(Modifier.fillMaxWidth().padding(horizontal=18.dp)){
    Text("Quick controls",color=ink,fontWeight=FontWeight.Bold);Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     ToggleTile("Ad block",adBlock,{adBlock=it;save("adblock",it)},Modifier.weight(1f))
     ToggleTile("Night",night,{night=it;save("night",it)},Modifier.weight(1f))
     ToggleTile("Desktop",desktop,{desktop=it;tabs.forEach{t->t.web?.settings?.userAgentString=if(it)desktopAgent() else WebSettings.getDefaultUserAgent(ctx)}},Modifier.weight(1f))
    }
    Spacer(Modifier.height(12.dp))
    listOf("New private tab","Bookmarks","History","Downloads","Find in page","Save page as PDF","Share","Settings").forEach{item->
     Row(Modifier.fillMaxWidth().clickable{menu=false;when(item){
      "New private tab"->openTab(true)
      "Settings"->settingsPage=true
      "Downloads"->ctx.startActivity(android.content.Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
      "Find in page"->findDialog=true
      "Save page as PDF"->{val pm=ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager;current?.web?.createPrintDocumentAdapter("Floorp")?.let{pm.print("Floorp page",it,PrintAttributes.Builder().build())}}
      "Share"->{val i=android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT,address);ctx.startActivity(android.content.Intent.createChooser(i,"Share page"))}
     }}.padding(vertical=13.dp),verticalAlignment=Alignment.CenterVertically){
      Icon(when(item){"Downloads"->Icons.Default.Download;"History"->Icons.Default.History;"Bookmarks"->Icons.Default.Bookmark;"Settings"->Icons.Default.Settings;"Share"->Icons.Default.Share;else->Icons.Default.OpenInNew},null,tint=amber)
      Spacer(Modifier.width(14.dp));Text(item,color=ink)
     }
    };Spacer(Modifier.height(20.dp))
   }
  }
  if(findDialog)AlertDialog(onDismissRequest={findDialog=false},title={Text("Find in page")},text={var q by remember{mutableStateOf("")};OutlinedTextField(q,{q=it;current?.web?.findAllAsync(it)},label={Text("Search text")})},confirmButton={TextButton(onClick={findDialog=false}){Text("Close")}})
 }
}

@Composable private fun BottomAction(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String,click:()->Unit){TextButton(onClick=click){Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(icon,null,tint=ink,modifier=Modifier.size(20.dp));Text(label,color=muted,fontSize=9.sp)}}}

@Composable private fun HomePage(open:(String)->Unit){
 var query by remember{mutableStateOf("")}
 val links=listOf("Google" to "https://google.com","YouTube" to "https://youtube.com","Wikipedia" to "https://wikipedia.org","Facebook" to "https://facebook.com","Reddit" to "https://reddit.com","GitHub" to "https://github.com")
 LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp)){
  item{
   Spacer(Modifier.height(34.dp));Text("Floorp",color=ink,fontSize=36.sp,fontWeight=FontWeight.Light,modifier=Modifier.fillMaxWidth(),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
   Text("A calmer way to explore",color=muted,fontSize=12.sp,modifier=Modifier.fillMaxWidth(),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
   Spacer(Modifier.height(22.dp))
   Row(Modifier.fillMaxWidth().background(surface,RoundedCornerShape(24.dp)).padding(13.dp),verticalAlignment=Alignment.CenterVertically){
    Icon(Icons.Default.Search,null,tint=coral);Spacer(Modifier.width(8.dp))
    BasicTextField(query,{query=it},Modifier.weight(1f),singleLine=true,textStyle=androidx.compose.ui.text.TextStyle(color=ink),decorationBox={inner->if(query.isEmpty())Text("Search or enter address",color=muted);inner()})
    IconButton(onClick={open(query)}){Icon(Icons.Default.ArrowForward,null,tint=coral)}
   }
   Spacer(Modifier.height(24.dp));Text("SPEED DIAL",color=muted,fontSize=11.sp,fontWeight=FontWeight.Bold)
  }
  items(links.chunked(3)){row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){row.forEach{(name,url)->Column(Modifier.weight(1f).clickable{open(url)}.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally){Box(Modifier.size(48.dp).background(elevated,CircleShape),contentAlignment=Alignment.Center){Text(name.take(1),color=coral,fontSize=20.sp,fontWeight=FontWeight.Bold)};Text(name,color=ink,fontSize=11.sp)}}}}
  item{
   Spacer(Modifier.height(20.dp));Text("DISCOVER",color=muted,fontSize=11.sp,fontWeight=FontWeight.Bold)
   listOf("Explore the web with fewer distractions","Your tabs, bookmarks and downloads in one place","Private browsing stays on this device").forEach{title->Row(Modifier.fillMaxWidth().padding(vertical=5.dp).background(surface,RoundedCornerShape(13.dp)).padding(15.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Public,null,tint=amber);Spacer(Modifier.width(12.dp));Text(title,color=ink,fontSize=13.sp)}}
  }
 }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable private fun BrowserView(ctx:Context,tab:TabState,block:Boolean,night:Boolean,desktop:Boolean,onProgress:(Int)->Unit,onTitle:(String)->Unit,onUrl:(String)->Unit){
 AndroidView(factory={
  (tab.web?:WebView(ctx).apply{
   layoutParams=ViewGroup.LayoutParams(-1,-1);setBackgroundColor(android.graphics.Color.rgb(18,18,20))
   settings.javaScriptEnabled=true;settings.domStorageEnabled=true;settings.loadsImagesAutomatically=true;settings.useWideViewPort=true;settings.loadWithOverviewMode=true;settings.mixedContentMode=WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
   settings.userAgentString=if(desktop)desktopAgent() else WebSettings.getDefaultUserAgent(ctx)
   webViewClient=object:WebViewClient(){
    override fun onPageStarted(v:WebView?,url:String?,favicon:Bitmap?){url?.let(onUrl)}
    override fun onPageFinished(v:WebView?,url:String?){onProgress(100);v?.title?.let(onTitle);url?.let(onUrl)}
    override fun onReceivedError(v:WebView?,r:WebResourceRequest?,e:WebResourceError?){if(r?.isForMainFrame==true)onProgress(0)}
    override fun shouldInterceptRequest(v:WebView?,r:WebResourceRequest?):WebResourceResponse?{
     val host=r?.url?.host?.lowercase(Locale.ROOT)?:return null
     if(block&&blockedHosts.any{host==it||host.endsWith("."+it)})return WebResourceResponse("text/plain","utf-8",403,"Blocked",emptyMap(),java.io.ByteArrayInputStream(ByteArray(0)))
     return super.shouldInterceptRequest(v,r)
    }
   }
   webChromeClient=object:WebChromeClient(){override fun onProgressChanged(v:WebView?,p:Int){onProgress(p)};override fun onReceivedTitle(v:WebView?,title:String?){title?.let(onTitle)}}
   setDownloadListener{url,ua,disposition,mime,_->
    val req=DownloadManager.Request(Uri.parse(url)).setMimeType(mime).addRequestHeader("User-Agent",ua).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,URLUtil.guessFileName(url,disposition,mime))
    (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
   }
   tab.web=this;if(tab.url.isNotBlank())loadUrl(tab.url)
  }).also{tab.web=it}
 },update={v->v.settings.userAgentString=if(desktop)desktopAgent() else WebSettings.getDefaultUserAgent(ctx);if(night)v.setBackgroundColor(android.graphics.Color.rgb(12,12,14))},modifier=Modifier.fillMaxSize())
}
private fun desktopAgent()="Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

@Composable private fun ToggleTile(name:String,value:Boolean,onChange:(Boolean)->Unit,modifier:Modifier=Modifier){
 Column(modifier.background(elevated,RoundedCornerShape(12.dp)).clickable{onChange(!value)}.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally){Icon(if(value)Icons.Default.CheckCircle else Icons.Default.Circle,null,tint=if(value)coral else muted);Text(name,color=ink,fontSize=10.sp)}
}
@Composable private fun TabsPage(tabs:List<TabState>,active:Int,select:(Int)->Unit,close:(Int)->Unit,new:()->Unit,privateTab:()->Unit){
 Column(Modifier.fillMaxSize().padding(16.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){Text("Tabs",color=ink,fontSize=23.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Text(tabs.size.toString()+" open",color=muted)}
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick=new,colors=ButtonDefaults.buttonColors(containerColor=coral)){Icon(Icons.Default.Add,null);Text("New tab")};OutlinedButton(onClick=privateTab){Icon(Icons.Default.VisibilityOff,null);Text("Private")}}
  LazyColumn{items(tabs){t->Row(Modifier.fillMaxWidth().padding(vertical=5.dp).background(if(t.id==active)elevated else surface,RoundedCornerShape(12.dp)).clickable{select(t.id)}.padding(12.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Language,null,tint=coral);Spacer(Modifier.width(10.dp));Column(Modifier.weight(1f)){Text(t.title,color=ink,maxLines=1);Text(t.url.ifBlank{"Start page"},color=muted,fontSize=10.sp,maxLines=1)};IconButton(onClick={close(t.id)}){Icon(Icons.Default.Close,null,tint=muted)}}}}
 }
}
@Composable private fun SettingsPage(ad:Boolean,night:Boolean,desktop:Boolean,back:()->Unit,onAd:(Boolean)->Unit,onNight:(Boolean)->Unit,onDesktop:(Boolean)->Unit){
 LazyColumn(Modifier.fillMaxSize().padding(horizontal=18.dp)){
  item{
   Row(Modifier.padding(vertical=15.dp),verticalAlignment=Alignment.CenterVertically){IconButton(onClick=back){Icon(Icons.Default.ArrowBack,null,tint=ink)};Text("Settings",color=ink,fontSize=22.sp,fontWeight=FontWeight.Bold)}
   Text("GENERAL",color=amber,fontSize=11.sp,fontWeight=FontWeight.Bold)
   PreferenceSwitch("Ad blocking","Block known advertising hosts",ad,onAd)
   PreferenceSwitch("Night mode","Dark browsing surfaces",night,onNight)
   PreferenceSwitch("Desktop site","Request desktop website versions",desktop,onDesktop)
   Spacer(Modifier.height(12.dp));Text("APPEARANCE",color=amber,fontSize=11.sp,fontWeight=FontWeight.Bold)
   PreferenceRow("Theme","Dark");PreferenceRow("Accent color","Floorp coral");PreferenceRow("Wallpaper","Night sky");PreferenceRow("Toolbar layout","Bottom toolbar")
   Spacer(Modifier.height(12.dp));Text("PRIVACY & SECURITY",color=amber,fontSize=11.sp,fontWeight=FontWeight.Bold)
   PreferenceRow("Clear browsing data","History, cookies and cache");PreferenceRow("Cookie controls","Website storage settings");PreferenceRow("Safe browsing","Android WebView security")
   Spacer(Modifier.height(12.dp));Text("DOWNLOADS",color=amber,fontSize=11.sp,fontWeight=FontWeight.Bold);PreferenceRow("Download location","Public Downloads folder")
   Spacer(Modifier.height(12.dp));Text("ABOUT",color=amber,fontSize=11.sp,fontWeight=FontWeight.Bold);PreferenceRow("Floorp Browser","Version 1.0.0")
  }
 }
}
@Composable private fun PreferenceSwitch(title:String,subtitle:String,value:Boolean,change:(Boolean)->Unit){Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(title,color=ink);Text(subtitle,color=muted,fontSize=11.sp)};Switch(value,change,colors=SwitchDefaults.colors(checkedTrackColor=coral))}}
@Composable private fun PreferenceRow(title:String,subtitle:String){Column(Modifier.fillMaxWidth().padding(vertical=10.dp)){Text(title,color=ink);Text(subtitle,color=muted,fontSize=11.sp)}}
