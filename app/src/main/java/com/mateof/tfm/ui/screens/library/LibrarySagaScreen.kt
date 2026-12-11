package com.mateof.tfm.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.model.SagaDetailDto
import com.mateof.tfm.data.model.SagaDto
import com.mateof.tfm.data.repo.LibraryRepository
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.LoadingBox
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SagaUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val saga: SagaDetailDto? = null
)

@HiltViewModel
class LibrarySagaViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: LibraryRepository
) : ViewModel() {

    private val id: String = savedState.get<String>("id") ?: ""

    private val _state = MutableStateFlow(SagaUiState())
    val state = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = it.saga == null, error = null) }
        viewModelScope.launch {
            runCatching { repo.saga(id) }
                .onSuccess { saga -> _state.update { it.copy(loading = false, saga = saga) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }
}

/** A saga: every movie of it, the ones in the library open their page, the others are shown dimmed. */
@Composable
fun LibrarySagaScreen(navController: NavHostController, vm: LibrarySagaViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    LaunchedEffect(Unit) { vm.load() }

    Column(Modifier.fillMaxSize()) {
        val saga = state.saga
        ScreenHeader(
            saga?.name ?: "Saga",
            subtitle = saga?.let { "${it.owned} de ${it.total} en la biblioteca" },
            onBack = { navController.popBackStack() }
        )
        when {
            state.loading -> LoadingBox()
            state.error != null -> ErrorState(message = state.error!!, onRetry = vm::load)
            saga != null -> LazyVerticalGrid(
                columns = GridCells.Adaptive(112.dp),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                saga.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "overview") {
                        Text(
                            overview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                        )
                    }
                }
                items(saga.parts, key = { it.providerId ?: it.title }) { part ->
                    val item = part.item
                    if (item != null) {
                        PosterCard(
                            item = item,
                            posterUrl = urls.absolute(item.posterUrl ?: part.posterUrl),
                            onClick = { navController.navigate(Routes.libraryItem(item.id)) }
                        )
                    } else {
                        // Not in the library: what it is, without a page to open
                        Column(Modifier.alpha(0.45f)) {
                            RemoteImage(
                                url = urls.absolute(part.posterUrl),
                                fallbackIcon = Icons.Outlined.Movie,
                                tint = TfmTheme.colors.video,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                            )
                            Text(part.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 2.dp))
                            Text(listOfNotNull(part.year?.toString(), "No está").joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

/** A saga in the list of sagas of the library. */
@Composable
fun SagaCard(saga: SagaDto, posterUrl: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        RemoteImage(
            url = posterUrl,
            fallbackIcon = Icons.Outlined.Movie,
            tint = TfmTheme.colors.video,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
        )
        Text(saga.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 2.dp))
        Text(
            listOfNotNull("${saga.owned} películas", saga.years).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
        )
    }
}
