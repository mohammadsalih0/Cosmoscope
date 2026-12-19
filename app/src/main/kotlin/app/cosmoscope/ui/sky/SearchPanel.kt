package app.cosmoscope.ui.sky

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.core.catalog.ResolvedObject
import app.cosmoscope.places.PlacesController
import app.cosmoscope.search.CatalogState
import app.cosmoscope.search.OnlineState
import app.cosmoscope.search.SearchController
import app.cosmoscope.search.subtitle
import app.cosmoscope.ui.glass.GlassSurface
import app.cosmoscope.ui.glass.ErrorNote
import app.cosmoscope.errors.Friendly
import app.cosmoscope.ui.theme.CosmosColors
import dev.chrisbanes.haze.HazeState

/**
 * Offline catalogue matches appear as you type. Online matches (SIMBAD/NED via Sesame) are shown
 * in their own section ALONGSIDE them, fetched when you tap "Also search online" or press the
 * keyboard's search key, so typed text is only sent over the network when you ask.
 */
@Composable
internal fun SearchPanel(hazeState: HazeState, search: SearchController, places: PlacesController, onPick: (ResolvedObject) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val outcome = search.outcome
    val results = outcome?.results.orEmpty()

    GlassSurface(hazeState, Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                BasicTextField(
                    value = search.query,
                    onValueChange = search::onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                    cursorBrush = SolidColor(CosmosColors.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search.searchOnline() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    decorationBox = { inner ->
                        Box {
                            if (search.query.isEmpty()) {
                                Text("Search: M31, NGC 7000, Orion Nebula", color = Color.White.copy(alpha = 0.5f), fontSize = 18.sp)
                            }
                            inner()
                        }
                    },
                )
            }
            when (val c = search.catalog) {
                CatalogState.Loading -> Hint("Loading catalogue…")
                is CatalogState.Unavailable -> {
                    ErrorNote(Friendly.explain(c.reason, "The object catalogue couldn't be loaded."), Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                    if (search.query.isNotBlank()) OnlineSection(search, onPick)
                }
                is CatalogState.Ready -> if (search.query.isBlank()) {
                    Hint("${c.objects} deep-sky objects available offline")
                    if (places.favorites.isNotEmpty()) {
                        SectionLabel("Favourites")
                        ResultList(places.favorites, onPick, maxHeight = 130.dp)
                    }
                    if (places.recent.isNotEmpty()) {
                        SectionLabel("Recent")
                        ResultList(places.recent, onPick, maxHeight = 130.dp)
                        Text(
                            "Clear recent",
                            Modifier.clickable(role = Role.Button, onClick = places::clearRecent)
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            color = CosmosColors.Accent, fontSize = 13.sp,
                        )
                    }
                } else {
                    if (results.isNotEmpty()) {
                        SectionLabel("In the offline catalogue")
                        ResultList(results, onPick, maxHeight = 220.dp)
                    } else if (outcome != null) {
                        Hint("No match in the offline catalogue")
                    }
                    OnlineSection(search, onPick)
                }
            }
        }
    }
}

@Composable
private fun OnlineSection(search: SearchController, onPick: (ResolvedObject) -> Unit) {
    when (val o = search.online) {
        OnlineState.Idle -> {
            Text(
                "Also search online (SIMBAD/NED)",
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "Search online", onClick = search::searchOnline)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                color = CosmosColors.Accent, fontSize = 15.sp,
            )
            Hint("Sends your search text to CDS Sesame mirrors (Harvard, South Africa).")
        }
        OnlineState.Searching -> Hint("Searching online…")
        is OnlineState.Done -> {
            SectionLabel("Online (SIMBAD / NED)")
            when {
                o.outcome.results.isNotEmpty() -> ResultList(o.outcome.results, onPick, maxHeight = 140.dp)
                o.outcome.inconclusive -> ErrorNote(
                    Friendly.explainAll(o.outcome.failures.map { "${it.first}: ${it.second}" }, "Couldn't check the online name service."),
                    Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                else -> Hint("Not found online")
            }
        }
    }
}

@Composable
private fun ResultList(results: List<ResolvedObject>, onPick: (ResolvedObject) -> Unit, maxHeight: androidx.compose.ui.unit.Dp) {
    LazyColumn(Modifier.heightIn(max = maxHeight)) {
        items(results, key = { "${it.source}:${it.name}:${it.raDeg}" }) { r ->
            Column(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "Go to ${r.name}") { onPick(r) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(r.name, color = Color.White, fontSize = 16.sp)
                Text(r.subtitle(), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) =
    Text(text, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)

@Composable
private fun Hint(text: String, warn: Boolean = false) =
    Text(
        text, Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        color = if (warn) Color(0xFFFFD27A) else Color.White.copy(alpha = 0.6f), fontSize = 13.sp,
    )
