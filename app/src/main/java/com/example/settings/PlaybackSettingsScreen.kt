package com.example.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.PureStreamTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.settings.data.BufferSizePreset
import com.example.settings.data.StreamOrderPreference
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaybackSettingsScreen(
    viewModel: PlaybackSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val initialFocusRequester = remember { FocusRequester() }
    var userAgentInput by rememberSaveable { mutableStateOf(settings.customUserAgent) }
    var hasEditedUserAgent by rememberSaveable { mutableStateOf(false) }
    var savedBannerVisible by rememberSaveable { mutableStateOf(false) }

    RegisterTvInitialFocus(
        key = "playback_settings",
        focusRequester = initialFocusRequester,
        label = "buffer_preset_${BufferSizePreset.SMALL.name.lowercase()}",
        enabled = tvModeState.isTvMode,
    )

    LaunchedEffect(tvModeState.isTvMode) {
        if (tvModeState.isTvMode) {
            initialFocusRequester.requestFocusSafely()
        }
    }

    LaunchedEffect(settings.customUserAgent) {
        if (!hasEditedUserAgent) {
            userAgentInput = settings.customUserAgent
        }
    }

    val cardShape = RoundedCornerShape(18.dp)
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("playback_settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(brush = PureStreamThemeTokens.colors.headerGradient),
            ) {
                TopAppBar(
                    title = { Text(stringResource(R.string.playback_settings_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(shape = CircleShape)
                                .testTag("playback_settings_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(PureStreamThemeTokens.colors.headerBorder.copy(alpha = 0.45f)),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.playback_buffer_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.playback_buffer_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        val presets = BufferSizePreset.entries
                        val segmentColors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primary,
                            activeContentColor = MaterialTheme.colorScheme.onPrimary,
                            activeBorderColor = MaterialTheme.colorScheme.primary,
                            inactiveContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            inactiveBorderColor = MaterialTheme.colorScheme.outline,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            presets.forEachIndexed { index, preset ->
                                val labelRes = when (preset) {
                                    BufferSizePreset.SMALL -> R.string.playback_buffer_small
                                    BufferSizePreset.MEDIUM -> R.string.playback_buffer_medium
                                    BufferSizePreset.LARGE -> R.string.playback_buffer_large
                                    BufferSizePreset.LARGE_HIGH_BITRATE -> R.string.playback_buffer_large_high_bitrate
                                }
                                val itemShape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = presets.size,
                                )
                                SegmentedButton(
                                    selected = settings.bufferSize == preset,
                                    onClick = { viewModel.setBufferSize(preset) },
                                    shape = itemShape,
                                    colors = segmentColors,
                                    modifier = Modifier
                                        .then(
                                            if (index == 0) {
                                                Modifier.focusRequester(initialFocusRequester)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .tvFocusStyle(
                                            shape = itemShape,
                                            focusLabel = "buffer_preset_${preset.name.lowercase()}",
                                        )
                                        .testTag("buffer_preset_${preset.name.lowercase()}"),
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.playback_subtitle_lang_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.playback_subtitle_lang_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        val langOptions = listOf(
                            "" to R.string.playback_subtitle_lang_off,
                            "en" to R.string.playback_subtitle_lang_en,
                            "es" to R.string.playback_subtitle_lang_es,
                            "fr" to R.string.playback_subtitle_lang_fr,
                            "de" to R.string.playback_subtitle_lang_de,
                            "it" to R.string.playback_subtitle_lang_it,
                            "pt" to R.string.playback_subtitle_lang_pt,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            langOptions.forEach { (langCode, labelRes) ->
                                val isSelected = settings.preferredSubtitleLanguage.equals(langCode, ignoreCase = true)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.setPreferredSubtitleLanguage(langCode) },
                                    label = { Text(stringResource(labelRes)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier
                                        .tvFocusStyle(RoundedCornerShape(12.dp))
                                        .testTag("sub_lang_${langCode.ifBlank { "off" }}"),
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.playback_stream_order_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.playback_stream_order_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        val orderOptions = listOf(
                            StreamOrderPreference.DIRECT_FIRST to R.string.playback_stream_order_direct_first,
                            StreamOrderPreference.TORRENT_FIRST to R.string.playback_stream_order_torrent_first,
                            StreamOrderPreference.MIXED_BY_QUALITY to R.string.playback_stream_order_mixed_quality,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            orderOptions.forEach { (order, labelRes) ->
                                val isSelected = settings.streamOrder == order
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.setStreamOrder(order) },
                                    label = { Text(stringResource(labelRes)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(
                                            RoundedCornerShape(12.dp),
                                            focusLabel = "stream_order_${order.name.lowercase()}",
                                        )
                                        .testTag("stream_order_${order.name.lowercase()}"),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Text(
                            text = stringResource(R.string.playback_torrent_streams_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.playback_torrent_streams_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilterChip(
                                selected = settings.showTorrentStreams,
                                onClick = { viewModel.setShowTorrentStreams(true) },
                                label = { Text(stringResource(R.string.playback_torrent_streams_show)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(
                                        RoundedCornerShape(12.dp),
                                        focusLabel = "torrent_streams_show",
                                    )
                                    .testTag("torrent_streams_show"),
                            )
                            FilterChip(
                                selected = !settings.showTorrentStreams,
                                onClick = { viewModel.setShowTorrentStreams(false) },
                                label = { Text(stringResource(R.string.playback_torrent_streams_hide)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(
                                        RoundedCornerShape(12.dp),
                                        focusLabel = "torrent_streams_hide",
                                    )
                                    .testTag("torrent_streams_hide"),
                            )
                        }
                    }
                }

                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.playback_user_agent_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.playback_user_agent_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        val fieldShape = RoundedCornerShape(14.dp)
                        PureStreamTextField(
                            value = userAgentInput,
                            onValueChange = {
                                userAgentInput = it
                                hasEditedUserAgent = true
                                savedBannerVisible = false
                            },
                            label = { Text(stringResource(R.string.playback_user_agent_label)) },
                            placeholder = { Text(stringResource(R.string.playback_user_agent_placeholder)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            shape = fieldShape,
                            colors = pureStreamTextFieldColors(),
                            focusLabel = "playback_user_agent_input",
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("playback_user_agent_input"),
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Button(
                                onClick = {
                                    viewModel.setCustomUserAgent(userAgentInput)
                                    hasEditedUserAgent = false
                                    savedBannerVisible = true
                                },
                                modifier = Modifier
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("playback_user_agent_save"),
                            ) {
                                Text(stringResource(R.string.action_save))
                            }
                            if (userAgentInput.isNotBlank() || settings.customUserAgent.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        userAgentInput = ""
                                        hasEditedUserAgent = false
                                        viewModel.setCustomUserAgent("")
                                        savedBannerVisible = true
                                    },
                                    modifier = Modifier
                                        .tvFocusStyle(RoundedCornerShape(50))
                                        .testTag("playback_user_agent_reset"),
                                ) {
                                    Text(stringResource(R.string.playback_user_agent_reset))
                                }
                            }
                        }

                        if (savedBannerVisible) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.playback_settings_saved),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
