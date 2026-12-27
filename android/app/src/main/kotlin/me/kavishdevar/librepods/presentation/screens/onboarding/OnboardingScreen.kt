package me.kavishdevar.librepods.presentation.screens.onboarding

import android.content.Context
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.common.ShapeArtwork
import me.kavishdevar.librepods.presentation.components.primitives.FittingColumn
import me.kavishdevar.librepods.presentation.components.primitives.ShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.rememberPageFit
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.LocalPageIsTight
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.utils.XposedState
import me.kavishdevar.librepods.utils.bypassDeviceCheck
import me.kavishdevar.librepods.utils.isSupported

private enum class OnboardingPage {
    Welcome,
    PrivacyPolicy,
    NotSupported,
    Permissions
}

@Composable
fun OnboardingScreen(
    onOnboardingComplete: () -> Unit,
) {
    val context = LocalContext.current
    val sharedPreferences = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val isSupported = isSupported(sharedPreferences) || XposedState.bluetoothScopeEnabled

    // someone who already knows the app only has to allow it to use Bluetooth again
    val firstPage = remember {
        val appState = (context.applicationContext as LibrePodsApplication).appDataRepository.state.value
        if (appState.hasCompletedOnboarding) OnboardingPage.Permissions else OnboardingPage.Welcome
    }
    var page by rememberSaveable { mutableStateOf(firstPage) }
    val previousPage = if (page == firstPage) null else when (page) {
        OnboardingPage.Welcome -> null
        OnboardingPage.PrivacyPolicy -> OnboardingPage.Welcome
        OnboardingPage.NotSupported -> OnboardingPage.PrivacyPolicy
        OnboardingPage.Permissions -> if (isSupported) OnboardingPage.PrivacyPolicy else OnboardingPage.NotSupported
    }

    val scope = rememberCoroutineScope()
    val transitionState = remember { SeekableTransitionState(page) }

    LaunchedEffect(page) {
        transitionState.animateTo(page)
    }

    PredictiveBackHandler(enabled = previousPage != null) { progress ->
        if (previousPage == null) return@PredictiveBackHandler
        try {
            progress.collect { transitionState.seekTo(it.progress, targetState = previousPage) }
            page = previousPage
        } catch (e: CancellationException) {
            scope.launch { transitionState.animateTo(page) }
            throw e
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OnboardingProgress(
            page = page,
            isSupported = isSupported,
            modifier = Modifier
                .widthIn(max = PageMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        )

        val slideSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

        rememberTransition(transitionState, label = "onboarding").AnimatedContent(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = PageMaxWidth)
                .fillMaxWidth(),
            transitionSpec = {
                val direction = if (targetState > initialState) SlideDirection.Start else SlideDirection.End
                (slideIntoContainer(direction, slideSpec) + fadeIn(fadeSpec))
                    .togetherWith(slideOutOfContainer(direction, slideSpec) + fadeOut(fadeSpec))
                    .using(SizeTransform(clip = false))
            }
        ) { currentPage ->
            when (currentPage) {
                OnboardingPage.Welcome -> WelcomePage(
                    onForward = { page = OnboardingPage.PrivacyPolicy }
                )

                OnboardingPage.PrivacyPolicy -> Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    OnboardingPageTitle(
                        text = stringResource(R.string.privacy_policy),
                        imageVector = SettingsIcons.Shield,
                        polygon = MaterialShapes.Cookie6Sided
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    PrivacyPolicyPage(
                        onForward = {
                            page = if (isSupported) OnboardingPage.Permissions else OnboardingPage.NotSupported
                        }
                    )
                }

                OnboardingPage.NotSupported -> Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    OnboardingPageTitle(
                        text = stringResource(R.string.not_supported),
                        imageVector = Icons.Default.Warning,
                        polygon = MaterialShapes.SoftBurst
                    )
                    NotSupportedPage(
                        bypassCompatibilityCheck = {
                            bypassDeviceCheck(sharedPreferences)
                        }
                    )
                }

                OnboardingPage.Permissions -> Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    OnboardingPageTitle(
                        text = stringResource(R.string.permissions),
                        imageVector = Icons.Default.Lock,
                        polygon = MaterialShapes.Cookie9Sided
                    )
                    PermissionsPage(
                        onBackward = { if (previousPage != null) page = previousPage },
                        onForward = onOnboardingComplete
                    )
                }
            }
        }
    }
}

private val PageMaxWidth = 640.dp

/** How far the user is. The page for unsupported devices only counts on these devices. */
@Composable
private fun OnboardingProgress(
    page: OnboardingPage,
    isSupported: Boolean,
    modifier: Modifier = Modifier
) {
    val pages = OnboardingPage.entries.filter { !isSupported || it != OnboardingPage.NotSupported }
    val progress by animateFloatAsState(
        targetValue = (pages.indexOf(page) + 1f) / pages.size,
        animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
        label = "onboardingProgress"
    )

    LinearWavyProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier,
        // the wave stands still: users read for some time here
        waveSpeed = 0.dp
    )
}

/** What's under the title of a page. It gets tighter if it's a bit too tall, like the pages of settings, and only then it scrolls. */
@Composable
internal fun OnboardingPageContent(
    page: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val fit = rememberPageFit(page)

    CompositionLocalProvider(LocalPageIsTight provides fit.isTight) {
        FittingColumn(
            fit = fit,
            topPadding = 0.dp,
            bottomPadding = 0.dp,
            gap = if (isCompact()) 12.dp else 16.dp,
            modifier = modifier
                .layout { measurable, constraints ->
                    fit.pageHeight = constraints.maxHeight
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                .verticalScroll(rememberScrollState()),
            content = content
        )
    }
}

@Composable
private fun OnboardingPageTitle(
    text: String,
    imageVector: ImageVector,
    polygon: RoundedPolygon
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShapedIcon(
            imageVector = imageVector,
            polygon = polygon,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            size = 64.dp
        )
        Text(
            text = text,
            style = MaterialTheme.typography.headlineMediumEmphasized.copy(hyphens = Hyphens.Auto),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
    }
}

@Composable
private fun WelcomePage(
    onForward: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // the picture gets the space that the text leaves
            BoxWithConstraints(
                modifier = Modifier.weight(1f, fill = false),
                contentAlignment = Alignment.Center
            ) {
                val size = minOf(maxWidth * 0.9f, maxHeight, 340.dp)
                if (size >= 80.dp) ShapeArtwork(imageVector = MaterialIcons.AirPodsPro3, size = size)
            }
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.welcome_to_appname),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displayLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 28.sp,
                        maxFontSize = MaterialTheme.typography.displayLargeEmphasized.fontSize
                    ),
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.app_description),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        val buttonHeight = 80.dp
        Button(
            onClick = buzzing(onClick = onForward),
            shapes = ButtonDefaults.shapesFor(buttonHeight),
            contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = buttonHeight)
        ) {
            Text(
                text = stringResource(R.string.next_step),
                style = MaterialTheme.typography.headlineSmallEmphasized
            )
            Spacer(modifier = Modifier.size(ButtonDefaults.iconSpacingFor(buttonHeight)))
            Icon(
                imageVector = Icons.AutoMirrored.Default.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.iconSizeFor(buttonHeight))
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Preview
@Composable
fun OnboardingScreenPreview() {
    LibrePodsTheme {
        OnboardingScreen {}
    }
}
