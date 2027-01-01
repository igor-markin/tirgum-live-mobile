package app.tirgumlive.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.License
import app.tirgumlive.Licenses
import app.tirgumlive.R
import app.tirgumlive.Report

const val AUTHOR_GITHUB = "https://github.com/igor-markin"
const val AUTHOR_LINKEDIN = "https://www.linkedin.com/in/markin-pro"
const val REPOSITORY = "https://github.com/igor-markin/tirgum-live-mobile"

/** «О приложении»: the author first, then everything made by others that the app stands on, with licences. */
@Composable
fun AboutScreen(state: AppState, back: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val uris = LocalUriHandler.current
    val all = remember(state.exactOffered) { Licenses.shown(Licenses.load(context), state.exactOffered) }
    var failed by remember { mutableStateOf<String?>(null) }
    // no browser or no mail app: the address itself is shown, to copy by hand
    fun open(address: String) { failed = if (runCatching { uris.openUri(address) }.isSuccess) null else address.removePrefix("mailto:") }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(stringResource(R.string.about_title), back = back)
        failed?.let { Notice(stringResource(R.string.about_no_app, it), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        LazyColumn(Modifier.weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.about_author), stringResource(R.string.about_photo), Modifier.size(128.dp).clip(CircleShape))
                    T(stringResource(R.string.about_author), 17.sp, p.text, line = 25.sp, align = TextAlign.Center)
                    Btn(stringResource(R.string.about_hiring), Modifier.fillMaxWidth(), minHeight = 52.dp, size = 16.sp) { open("mailto:${Report.TO}") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((name, address) in listOf("GitHub" to AUTHOR_GITHUB, "LinkedIn" to AUTHOR_LINKEDIN, Report.TO to "mailto:${Report.TO}"))
                            Btn(name, minHeight = 48.dp, size = 15.sp, sidePadding = 14.dp, container = p.secondaryBox, content = p.onSecondaryBox) { open(address) }
                    }
                    T(stringResource(R.string.version_line, state.version), 14.sp, p.muted)
                }
                Link(stringResource(R.string.about_code), REPOSITORY.removePrefix("https://")) { open(REPOSITORY) }
            }
            item {
                SectionTitle(stringResource(R.string.about_how))
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (line in listOfNotNull(R.string.about_how_hear, R.string.about_how_translate, R.string.about_how_exact.takeIf { state.exactOffered },
                        R.string.about_how_call.takeIf { app.tirgumlive.Parts.callSound } ?: R.string.about_how_mic, R.string.about_how_record, R.string.about_how_app))
                        T(stringResource(line), 15.sp, p.text, line = 21.sp)
                }
            }
            for (section in Licenses.SECTIONS) {
                item { SectionTitle(stringResource(sectionName(section))) }
                items(all.filter { it.section == section }) { LicenseRow(it, ::open) }
            }
        }
    }
}

private fun sectionName(section: String) = when (section) {
    "app" -> R.string.about_in_app
    "download" -> R.string.about_downloaded
    else -> R.string.about_libraries
}

/** The name opens the project, the licence opens its text. */
@Composable
private fun LicenseRow(l: License, open: (String) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        T(l.name + " ↗", 16.sp, p.text, FontWeight.Medium, line = 22.sp,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open(l.project) }.padding(top = 14.dp))
        T(stringResource(R.string.about_licence, l.licence), 14.sp, p.primary, line = 20.sp,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open(l.text) }.padding(top = 4.dp))
    }
}

@Composable
private fun Link(title: String, address: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        T("$title ↗", 16.sp, p.text, FontWeight.Medium, line = 22.sp)
        T(address, 14.sp, p.muted, line = 20.sp)
    }
}
