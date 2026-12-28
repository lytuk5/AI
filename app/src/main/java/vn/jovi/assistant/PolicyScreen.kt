package vn.jovi.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object PolicyScreen {
    @JvmStatic
    fun show(activity: ComponentActivity, review: Boolean, onConfirm: Runnable) {
        activity.setContent {
            val night = isSystemInDarkTheme()
            DisposableEffect(activity, night) {
                val bars = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                val status = bars.isAppearanceLightStatusBars
                val navigation = bars.isAppearanceLightNavigationBars
                bars.isAppearanceLightStatusBars = !night
                bars.isAppearanceLightNavigationBars = !night
                onDispose {
                    bars.isAppearanceLightStatusBars = status
                    bars.isAppearanceLightNavigationBars = navigation
                }
            }
            val scheme = if (night) darkColorScheme(
                primary = Color(0xFF94DEBE), onPrimary = Color(0xFF003829),
                background = Color(0xFF101C19), onBackground = Color(0xFFE1F0E9),
                surface = Color(0xFF1C2D27), onSurface = Color(0xFFE1F0E9),
                onSurfaceVariant = Color(0xFFBDD0C7)
            ) else lightColorScheme(
                primary = Color(0xFF116B5E), onPrimary = Color.White,
                background = Color(0xFFF6F9F8), onBackground = Color(0xFF172D29),
                surface = Color.White, onSurface = Color(0xFF172D29),
                onSurfaceVariant = Color(0xFF405953)
            )
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize(), color = scheme.background) {
                    val wash = if (night) Color(0xFF17342D) else Color(0xFFE1F5EF)
                    val end = with(LocalDensity.current) { 220.dp.toPx() }
                    BoxWithConstraints(Modifier.background(Brush.verticalGradient(listOf(wash, scheme.background), endY = end)).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                        // Keep confirmation reachable even in landscape or with large system text.
                        val compact = maxHeight < 480.dp || LocalDensity.current.fontScale > 1.4f
                        val page = Modifier.widthIn(max = 600.dp).fillMaxSize()
                        val scroll = rememberScrollState()
                        Column(if (compact) page.verticalScroll(scroll) else page) {
                            val body = if (compact) Modifier else Modifier.weight(1f).verticalScroll(scroll)
                            Column(body.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(painterResource(R.drawable.policy_bot), null, Modifier.size(24.dp), tint = scheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Jovi", Modifier.weight(1f), color = scheme.primary,
                                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    TextButton(onClick = { activity.finish() }, contentPadding = PaddingValues(0.dp)) {
                                        if (!review) {
                                            Icon(painterResource(R.drawable.policy_exit), null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(stringResource(if (review) R.string.policy_back else R.string.policy_exit))
                                    }
                                }
                                Text(stringResource(if (review) R.string.policy_review else R.string.policy_welcome),
                                    Modifier.semantics { heading() }, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.35).sp,
                                    fontWeight = FontWeight.Bold)
                                Text(stringResource(if (review) R.string.policy_review_intro else R.string.policy_intro),
                                    color = scheme.onSurfaceVariant, letterSpacing = 0.sp, lineHeight = 23.sp, modifier = Modifier.padding(bottom = 4.dp))
                                PolicySection(R.drawable.policy_terms, R.string.policy_terms, R.string.policy_terms_body)
                                PolicySection(R.drawable.policy_privacy, R.string.policy_privacy, R.string.policy_privacy_body)
                                PolicySection(R.drawable.policy_permissions, R.string.policy_permissions, R.string.policy_permissions_body)
                                Surface(shape = RoundedCornerShape(10.dp),
                                    color = if (night) Color(0xFF193F37) else Color(0xFFE5F2EF),
                                    contentColor = if (night) Color(0xFFBDEBDF) else Color(0xFF214D46)) {
                                    Row(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Icon(painterResource(R.drawable.policy_info), null, Modifier.padding(top = 1.dp).size(17.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.policy_control), letterSpacing = 0.sp,
                                            style = MaterialTheme.typography.bodyMedium, lineHeight = 19.sp)
                                    }
                                }
                            }
                            if (!review) Confirmation(onConfirm)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PolicySection(icon: Int, title: Int, detail: Int) {
        var open by rememberSaveable { mutableStateOf(false) }
        val status = stringResource(if (open) R.string.policy_expanded else R.string.policy_collapsed)
        val scheme = MaterialTheme.colorScheme
        Surface(shape = RoundedCornerShape(11.dp), shadowElevation = 1.dp,
            border = BorderStroke(1.dp, if (open) scheme.primary.copy(alpha = .55f) else scheme.onSurface.copy(alpha = .12f))) {
            Column(Modifier.animateContentSize()) {
                Surface(onClick = { open = !open }, modifier = Modifier.semantics { stateDescription = status }) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(icon), null, Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(title), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
                        Spacer(Modifier.width(6.dp))
                        Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    }
                }
                if (open) Text(stringResource(detail), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }

    @Composable
    private fun Confirmation(onConfirm: Runnable) {
        // A tick is temporary. Only the explicit confirmation can accept the policy.
        var checked by remember { mutableStateOf(false) }
        val scheme = MaterialTheme.colorScheme
        val agreement = stringResource(R.string.policy_agree)
        val titles = listOf(stringResource(R.string.policy_terms), stringResource(R.string.policy_privacy))
        val caption = buildAnnotatedString {
            append(agreement)
            for (title in titles) {
                val start = agreement.indexOf(title, ignoreCase = true)
                if (start >= 0) addStyle(SpanStyle(color = scheme.primary), start, start + title.length)
            }
        }
        Surface(shadowElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                    onValueChange = { checked = it }).heightIn(min = 48.dp).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text(caption, letterSpacing = 0.sp, style = MaterialTheme.typography.bodyMedium)
                }
                val shape = RoundedCornerShape(10.dp)
                val start = if (isSystemInDarkTheme()) Color(0xFFACEBDD) else Color(0xFF15816F)
                val gradient = Brush.linearGradient(listOf(start, scheme.primary))
                val fill = if (checked) Modifier.background(gradient, shape) else Modifier
                Button(enabled = checked, onClick = {
                    if (checked) {
                        checked = false
                        onConfirm.run()
                    }
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).then(fill), shape = shape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = scheme.onPrimary,
                        disabledContentColor = scheme.onSurfaceVariant)) {
                    Text(stringResource(R.string.policy_confirm), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
