package app.nava.sms.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import app.nava.sms.data.Conversation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

@Composable fun GlyphButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick=onClick) { Icon(icon,label,Modifier.size(25.dp)) }
}
@Composable fun Avatar(name: String, photo: String? = null, spam: Boolean = false, blocked: Boolean = false,
    selected: Boolean = false, size: Dp = 54.dp) {
    val colors=MaterialTheme.colorScheme
    val context=LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null,photo) {
        value=if(photo==null) null else withContext(Dispatchers.IO) { runCatching {
            context.contentResolver.openInputStream(Uri.parse(photo))?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull() }
    }
    val avatarColors=listOf(Color(0xFFB5C8E7),Color(0xFFE1BDB4),Color(0xFFBDD3BA),Color(0xFFD2C1E4),Color(0xFFE7D49D))
    val color=avatarColors[(name.hashCode() and Int.MAX_VALUE)%avatarColors.size]
    Box(Modifier.size(size).clip(CircleShape).background(when { selected->colors.primary; blocked->Color.Transparent; spam->colors.surfaceContainerHigh; else->color }),contentAlignment=Alignment.Center) {
        when {
            selected -> Icon(Icons.Outlined.Check,null,tint=colors.onPrimary)
            blocked -> Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                val stroke=size.toPx()/12
                drawCircle(Color(0xFFA4A9AF),style=Stroke(stroke))
                val r=this.size.minDimension/2 * .69f
                drawLine(Color(0xFFA4A9AF),center-Offset(r,r),center+Offset(r,r),stroke)
            }
            spam -> Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                val radius=this.size.minDimension/2
                val p=Path()
                for(i in 0..7) {
                    val angle=(PI/8+i*PI/4).toFloat()
                    val x=center.x+radius*cos(angle); val y=center.y+radius*sin(angle)
                    if(i==0) p.moveTo(x,y) else p.lineTo(x,y)
                }
                p.close(); drawPath(p,Color(0xFFFFB4AB))
                drawLine(Color(0xFF303136),Offset(center.x,center.y-radius*.5f),Offset(center.x,center.y+radius*.12f),radius*.17f)
                drawCircle(Color(0xFF303136),radius*.10f,Offset(center.x,center.y+radius*.48f))
            }
            bitmap!=null -> Image(bitmap!!,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            else -> Text(name.trim().firstOrNull()?.uppercase().orEmpty(),color=Color(0xFF29344A),fontSize=(size.value*.39).sp,fontWeight=FontWeight.Medium)
        }
    }
}
fun timeLabel(date: Long): String {
    val now=Calendar.getInstance(); val then=Calendar.getInstance().apply { timeInMillis=date }
    val same=now.get(Calendar.YEAR)==then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR)==then.get(Calendar.DAY_OF_YEAR)
    return SimpleDateFormat(if(same) "HH:mm" else if(System.currentTimeMillis()-date<6*86400000L) "EEE" else "MMM d",Locale.getDefault()).format(Date(date))
}
@Composable fun UnreadBadge(count: Int) {
    if(count>0) Box(Modifier.defaultMinSize(minWidth=21.dp).height(21.dp).clip(CircleShape)
        .background(MaterialTheme.colorScheme.primary).padding(horizontal=5.dp),contentAlignment=Alignment.Center) {
        Text(if(count>99) "99+" else count.toString(),color=MaterialTheme.colorScheme.onPrimary,fontSize=12.sp,fontWeight=FontWeight.Medium)
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun ConversationRow(c: Conversation, spam: Boolean, blocked: Boolean, selected: Boolean, onClick: ()->Unit, onLongClick: ()->Unit, compact: Boolean = false, featured: Boolean = false) {
    val colors=MaterialTheme.colorScheme; val unread=c.unread>0
    val design=LocalDesignTheme.current
    val styled = compact && design in listOf("modern","gradient","light")
    val highlight = styled && (featured || selected)
    val shape = RoundedCornerShape(20.dp)
    val previewAlignment=if(LocalLayoutDirection.current==LayoutDirection.Ltr) TextAlign.Left else TextAlign.Right
    Row(Modifier.fillMaxWidth().padding(horizontal=if(styled) 12.dp else 0.dp,vertical=if(styled) 2.dp else 0.dp)
        .clip(if(styled) shape else RectangleShape)
        .background(when {highlight && design=="light" -> Color(0xFFDCE2FC);highlight || selected -> colors.secondaryContainer;else -> Color.Transparent})
        .then(if(highlight && design=="gradient") Modifier.border(1.dp,Color(0xFF624187),shape) else Modifier)
        .combinedClickable(onClick=onClick,onLongClick=onLongClick)
        .padding(horizontal=if(styled) 14.dp else 16.dp,vertical=when {styled->14.dp;compact->22.dp;else->17.dp}),verticalAlignment=Alignment.CenterVertically) {
        Avatar(c.name,c.photo,spam,blocked,selected,size=if(styled) 52.dp else if(compact) 48.dp else 54.dp)
        Spacer(Modifier.width(if(styled) 18.dp else if(compact) 16.dp else 17.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(c.name,Modifier.weight(1f),fontSize=17.sp,fontWeight=if(styled) FontWeight.SemiBold else if(unread) FontWeight.Bold else FontWeight.Normal,letterSpacing=0.sp,
                    maxLines=1,overflow=TextOverflow.Ellipsis,style=LocalTextStyle.current.copy(textDirection=TextDirection.ContentOrLtr))
                Spacer(Modifier.width(8.dp))
                Text(timeLabel(c.last.date),fontSize=12.sp,color=colors.onSurfaceVariant,fontWeight=if(unread) FontWeight.Bold else FontWeight.Normal)
            }
            Spacer(Modifier.height(if(compact) 2.dp else 5.dp))
            Row(verticalAlignment=Alignment.Top) {
                Text(c.last.body.replace('\n',' '),Modifier.weight(1f),fontSize=15.sp,lineHeight=if(compact) 21.sp else 24.sp,
                    fontWeight=if(unread) FontWeight.SemiBold else FontWeight.Normal,
                    color=if(unread) colors.onSurface else colors.onSurfaceVariant,maxLines=if(compact) 1 else 2,overflow=TextOverflow.Ellipsis,
                    style=LocalTextStyle.current.copy(textDirection=TextDirection.ContentOrLtr,textAlign=previewAlignment))
                Column(horizontalAlignment=Alignment.End,modifier=Modifier.padding(start=8.dp,top=3.dp)) {
                    UnreadBadge(c.unread)
                    if(c.meta.pinned) Icon(Icons.Outlined.PushPin,null,Modifier.padding(top=5.dp).size(14.dp),tint=colors.onSurfaceVariant)
                }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PageBar(title: String, back: ()->Unit, actions: @Composable RowScope.()->Unit = {}) {
    val s=LocalWords.current
    TopAppBar(title={ Text(title,fontWeight=FontWeight.Normal,maxLines=1,overflow=TextOverflow.Ellipsis) },
        navigationIcon={ GlyphButton(Icons.AutoMirrored.Outlined.ArrowBack,s("Back","بازگشت"),back) },actions=actions,
        colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background),windowInsets=WindowInsets(0,0,0,0))
}
@Composable fun EmptyState(icon: ImageVector, title: String, subtitle: String) {
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        Column(Modifier.padding(38.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Box(Modifier.size(96.dp).clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),contentAlignment=Alignment.Center) {
                Icon(icon,null,Modifier.size(44.dp),tint=MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(24.dp)); Text(title,fontSize=22.sp,textAlign=TextAlign.Center)
            Spacer(Modifier.height(10.dp)); Text(subtitle,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
        }
    }
}
@Composable fun ConfirmDelete(count: Int, dismiss: ()->Unit, confirm: ()->Unit) {
    val s=LocalWords.current
    AlertDialog(onDismissRequest=dismiss,icon={Icon(Icons.Outlined.Delete,null)},title={Text(s("Delete messages?","حذف پیام‌ها؟"))},
        text={Text(s("Permanently delete $count messages from this phone? This cannot be undone.","$count پیام برای همیشه از گوشی حذف می‌شود. این کار قابل بازگشت نیست."))},
        confirmButton={TextButton(onClick=confirm){Text(s("Delete","حذف"),color=MaterialTheme.colorScheme.error)}},
        dismissButton={TextButton(onClick=dismiss){Text(s("Cancel","لغو"))}})
}
fun reasonText(reason: String, evidence: String, s: Words) = when(reason) {
    "MANUAL_BLOCK"->s("You blocked this sender","شما این فرستنده را مسدود کرده‌اید")
    "UNCONVENTIONAL_SENDER"->s("Unconventional sender number","ساختار غیرمتعارف شماره فرستنده")
    "PROMOTIONAL_CONTENT"->s("Promotional content: $evidence","محتوای تبلیغاتی: $evidence")
    else->s("Moved to spam","منتقل‌شده به هرزنامه")
}
