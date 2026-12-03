package com.filmto.app.feature.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.filmto.app.R
import com.filmto.app.core.ui.theme.FilmtoTheme

/**
 * 图库页（无状态）。
 *
 * 约定：Screen 只接收 UiState 与事件回调，不发请求、不做业务判断，
 * 因此任何状态都能被 @Preview 直接渲染。
 */
@Composable
fun GalleryScreen(
    state: GalleryUiState,
    onEvent: (GalleryEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (state) {
                GalleryUiState.Loading -> CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                )

                GalleryUiState.Empty -> EmptyContent(onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun EmptyContent(
    onEvent: (GalleryEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.gallery_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            modifier = Modifier.padding(top = 12.dp),
            text = stringResource(R.string.gallery_empty_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(
            modifier = Modifier.padding(top = 8.dp),
            onClick = { onEvent(GalleryEvent.Refresh) },
        ) {
            Text(
                text = stringResource(R.string.gallery_action_refresh),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Preview(name = "图库 · 空态", backgroundColor = 0xFFFAFAFA, showBackground = true)
@Composable
private fun GalleryScreenEmptyPreview() {
    FilmtoTheme {
        GalleryScreen(
            state = GalleryUiState.Empty,
            onEvent = {},
        )
    }
}
