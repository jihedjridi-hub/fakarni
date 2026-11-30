package com.fakarni.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fakarni.app.R
import com.fakarni.app.data.EventLog
import com.fakarni.app.geo.PlacesSetup
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.CircularBounds
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import kotlinx.coroutines.delay

private data class Hit(val id: String, val title: String, val subtitle: String)

/**
 * Our own search screen: a text field that stays open while you type, with Google's
 * suggestions below it. Errors are shown here instead of the screen closing silently.
 */
@Composable
fun SearchSheet(near: LatLng, onDismiss: () -> Unit, onPicked: (LatLng) -> Unit) {
    val context = LocalContext.current
    val ready = remember { PlacesSetup.ensure(context) }
    val client = remember { if (ready) Places.createClient(context) else null }
    val token = remember { AutocompleteSessionToken.newInstance() }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<Hit>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }

    fun fail(e: Exception) {
        val msg = e.message ?: e.toString()
        EventLog.add("Search failed: $msg")
        error = msg
        loading = false
    }

    LaunchedEffect(query) {
        error = null
        if (query.isBlank() || client == null) { hits = emptyList(); return@LaunchedEffect }
        delay(300)  // wait until typing pauses
        loading = true
        val req = FindAutocompletePredictionsRequest.builder()
            .setQuery(query.trim())
            .setSessionToken(token)
            .setLocationBias(CircularBounds.newInstance(near, 50_000.0))
            .build()
        client.findAutocompletePredictions(req)
            .addOnSuccessListener { r ->
                hits = r.autocompletePredictions.map { Hit(it.placeId, it.getPrimaryText(null).toString(), it.getSecondaryText(null).toString()) }
                loading = false
            }
            .addOnFailureListener { fail(it) }
    }
    LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }

    fun pick(h: Hit) {
        val c = client ?: return
        loading = true
        val req = FetchPlaceRequest.builder(h.id, listOf(Place.Field.LOCATION)).setSessionToken(token).build()
        c.fetchPlace(req)
            .addOnSuccessListener { r -> loading = false; r.place.location?.let { onPicked(it) } ?: onDismiss() }
            .addOnFailureListener { fail(it) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(12.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    leadingIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cancel)) }
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = null) }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                val err = error ?: if (!ready) "Places not initialised" else null
                if (err != null) {
                    Card(Modifier.fillMaxWidth().padding(top = 12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.search_error), style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(4.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else if (!loading && query.isNotBlank() && hits.isEmpty()) {
                    Text(stringResource(R.string.search_none), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    items(hits, key = { it.id }) { h ->
                        Row(Modifier.fillMaxWidth().clickable { pick(h) }.padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(h.title, style = MaterialTheme.typography.bodyLarge)
                                if (h.subtitle.isNotBlank()) Text(h.subtitle, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
