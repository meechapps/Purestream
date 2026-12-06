package com.example.vod

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.components.EmptyTabPlaceholder

@Composable
fun VodScreen(modifier: Modifier = Modifier) {
    EmptyTabPlaceholder(
        icon = Icons.Outlined.Movie,
        title = stringResource(R.string.vod_empty_title),
        subtitle = stringResource(R.string.vod_empty_subtitle),
        modifier = modifier.testTag("vod_empty_screen"),
    )
}
