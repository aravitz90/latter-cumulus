/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import kotlinx.coroutines.delay
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.mutableLongStateOf
import android.os.SystemClock
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.NavigationDrawer
import androidx.tv.material3.NavigationDrawerItem
import androidx.tv.material3.Text
import androidx.tv.material3.rememberDrawerState
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.BuildConfig
import com.owncloud.android.R
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.lib.common.utils.Log_OC
import com.owncloud.android.ui.activity.BaseActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.Spacer
import javax.inject.Inject
import com.nextcloud.client.jobs.BackgroundJobManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import android.widget.Toast
import androidx.compose.foundation.lazy.rememberLazyListState
import com.nextcloud.client.frame.PhotoFrame
import com.nextcloud.client.frame.PhotoFrameChooser
import com.owncloud.android.lib.resources.files.ToggleFavoriteRemoteOperation
import com.owncloud.android.operations.RemoveFileOperation
import com.owncloud.android.operations.RenameFileOperation

/**
 * The app on a TV: a menu down the left, rows of the newest photos, videos,
 * music and documents on Home, and every file in Files. Built for the remote
 * first (D-pad, OK, Back); a keyboard's arrows and Enter, and a mouse's
 * click, work the same way.
 */
class TvActivity : BaseActivity() {

    enum class Section(val label: Int, val icon: Int) {
        HOME(R.string.tv_home, R.drawable.ic_home),
        FILES(R.string.tv_files, R.drawable.folder),
        PHOTOS(R.string.tv_photos, R.drawable.ic_image_grey600),
        VIDEOS(R.string.tv_videos, R.drawable.ic_movie_grey600),
        MUSIC(R.string.tv_music, R.drawable.ic_music_grey600),
        SETTINGS(R.string.tv_settings, R.drawable.ic_settings)
    }

    private var client by mutableStateOf<NextcloudClient?>(null)
    private var section by mutableStateOf(Section.HOME)
    private val home = mutableStateMapOf<TvLibrary.Shelf, TvLoad<List<OCFile>>>()
    private val library = mutableStateMapOf<TvLibrary.Shelf, TvLoad<List<OCFile>>>()
    private var folderPath by mutableStateOf(OCFile.ROOT_PATH)
    private var folder by mutableStateOf<TvLoad<List<OCFile>>>(TvLoad.Loading)
    private var signOutAsk by mutableStateOf<com.nextcloud.client.account.User?>(null)
    private var signingOut by mutableStateOf(false)
    /* The file or folder OK was held on, with the list it's in, for its options box. */
    private var fileOptions by mutableStateOf<Pair<OCFile, List<OCFile>>?>(null)
    private var landing by mutableStateOf<TvLanding?>(null)
    /* The folder on its way, once it has taken long enough to say so. */
    private var folderWaiting by mutableStateOf(false)
    private var renameAsk by mutableStateOf<Pair<OCFile, List<OCFile>>?>(null)
    private var deleteAsk by mutableStateOf<Pair<OCFile, List<OCFile>>?>(null)
    private var screensaverName by mutableStateOf<String?>(null)

    @Inject
    lateinit var backgroundJobManager: BackgroundJobManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!user.isPresent) {
            // Signed out since (Settings > Sign out): start over the TV way.
            startActivity(TvStartActivity.next(this))
            finish()
            return
        }

        setContent { TvTheme(client) { Shell() } }
        lifecycleScope.launch { client = clientRepository.getNextcloudClient() }
        loadHome()
    }

    override fun onResume() {
        super.onResume()
        refreshScreensaverName()
    }

    // region Loading

    private fun loadHome(change: Change? = null) {
        HOME_ROWS.forEach { loadShelf(home, it, HOME_ROW_SIZE, change?.takeIf { held -> held.place == it }) }
    }

    private fun loadShelf(into: MutableMap<TvLibrary.Shelf, TvLoad<List<OCFile>>>, shelf: TvLibrary.Shelf, limit: Int, change: Change? = null) {
        val user = user.orElse(null) ?: return
        val capability = capabilities.orElse(null)
        if (capability == null) {
            into[shelf] = TvLoad.Failed
            return
        }
        if (into[shelf] !is TvLoad.Done) into[shelf] = TvLoad.Loading
        lifecycleScope.launch {
            val next = withContext(Dispatchers.IO) {
                // One quiet second try: a row that hits a passing network hiccup (the
                // server busy for a moment) should not leave "Try again" on Home.
                var result: TvLoad<List<OCFile>> = TvLoad.Failed
                for (attempt in 1..2) {
                    try {
                        result = TvLoad.Done(TvLibrary.shelf(this@TvActivity, user, storageManager, capability, shelf, limit))
                        break
                    } catch (e: IOException) {
                        Log_OC.w(TAG, "shelf $shelf (try $attempt): ${e.message}")
                        if (attempt == 1) delay(SHELF_RETRY_MS)
                    }
                }
                result
            }
            land(change, next)
            into[shelf] = next
        }
    }

    /* What the remote was on when a file was changed, to find its place in the new list. */
    private class Change(val place: Any, val path: String, val renamedTo: String?, val before: List<String>, val presses: Int)

    /* Called just before the new list is shown. Someone who has moved on meanwhile is left alone. */
    private fun land(change: Change?, next: TvLoad<List<OCFile>>) {
        if (change == null || change.presses != keyPresses || next !is TvLoad.Done) return
        landing = TvLanding.afterChange(change.before, change.path, change.renamedTo, next.items.map { it.remotePath })
            ?.let { TvLanding(change.place, it) }
    }

    private var folderJob: Job? = null
    private var folderNext = OCFile.ROOT_PATH

    /* A folder already on screen stays there until the next one is ready: taking its
       cards away first left the remote with nothing to be on, and it went to a button
       or the side menu. */
    private fun loadFolder(path: String, change: Change? = null, keepShowing: Boolean = section == Section.FILES) {
        val user = user.orElse(null) ?: return
        // A folder opened right after a change to a file: reloading the old one would cancel it.
        if (change != null && folderJob?.isActive == true && folderNext != path) return
        folderJob?.cancel()
        folderNext = path
        folderWaiting = false
        if (!keepShowing || folder !is TvLoad.Done) {
            folderPath = path
            folder = TvLoad.Loading
        }
        folderJob = lifecycleScope.launch {
            val slow = launch {
                delay(FOLDER_SLOW_MS)
                folderWaiting = true
            }
            val next = withContext(Dispatchers.IO) {
                try {
                    TvLoad.Done(TvLibrary.folder(this@TvActivity, user, storageManager, path))
                } catch (e: IOException) {
                    Log_OC.w(TAG, "folder: ${e.message}")
                    TvLoad.Failed
                }
            }
            slow.cancel()
            folderWaiting = false
            if (change != null) {
                land(change, next)
            } else if (next is TvLoad.Done && section == Section.FILES && !menuHasFocus) {
                landing = TvLanding.afterOpening(folderPath, next.items.map { it.remotePath })?.let { TvLanding(Section.FILES, it) }
            }
            folderPath = path
            folder = next
        }
    }

    private fun show(next: Section, change: Change? = null) {
        if (change == null) landing = null
        section = next
        when (next) {
            Section.PHOTOS -> loadShelf(library, TvLibrary.Shelf.PHOTOS, GRID_SIZE, change)
            Section.VIDEOS -> loadShelf(library, TvLibrary.Shelf.VIDEOS, GRID_SIZE, change)
            Section.MUSIC -> loadShelf(library, TvLibrary.Shelf.MUSIC, GRID_SIZE, change)
            Section.FILES -> if (folder !is TvLoad.Done) loadFolder(folderPath)
            else -> Unit
        }
    }

    // endregion

    // region Opening files

    private fun open(file: OCFile, row: List<OCFile>) {
        val office = capabilities.orElse(null)?.richDocumentsMimeTypeList.orEmpty().toSet()
        val kind = TvFileKinds.of(file.mimeType, file.remotePath, file.isFolder, office)
        when (kind) {
            TvFileKinds.Kind.FOLDER -> {
                val alreadyThere = section == Section.FILES
                section = Section.FILES
                loadFolder(file.remotePath, keepShowing = alreadyThere)
            }
            TvFileKinds.Kind.IMAGE -> {
                TvQueue.set(row.filter { TvFileKinds.of(it.mimeType, it.remotePath) == kind }, file)
                startActivity(Intent(this, TvViewerActivity::class.java))
            }
            TvFileKinds.Kind.VIDEO, TvFileKinds.Kind.AUDIO -> {
                TvQueue.set(row.filter { TvFileKinds.of(it.mimeType, it.remotePath) == kind }, file)
                startActivity(Intent(this, TvPlayerActivity::class.java))
            }
            else -> openInViewer(file)
        }
    }

    private fun openInViewer(file: OCFile) {
        TvQueue.set(listOf(file), file)
        startActivity(Intent(this, TvViewerActivity::class.java))
    }

    /* The phone's file menu, cut to what makes sense with a remote. */
    private fun optionsFor(file: OCFile, list: List<OCFile>): List<TvFileOption> {
        fun option(label: Int, run: () -> Unit) = TvFileOption(getString(label)) {
            fileOptions = null
            run()
        }
        // Server permission letters: N = may rename, D = may delete. No letters known yet means the phone's default: allowed.
        val rights = file.permissions
        val canRename = !file.isEncrypted && (rights == null || 'N' in rights)
        val canDelete = !file.isEncrypted && (rights == null || 'D' in rights)
        return buildList {
            add(option(R.string.frame_tv_open) { open(file, list) })
            if (!file.isFolder) {
                add(option(R.string.tv_open_with) { openElsewhere(file) })
            }
            add(
                option(if (file.isFavorite) R.string.tv_option_unfavorite else R.string.tv_option_favorite) {
                    favorite(file, list, !file.isFavorite)
                }
            )
            if (PhotoFrame.canUse(file)) add(option(R.string.frame_tv_ask_yes) { useAsScreensaver(file) })
            if (canRename) add(option(R.string.tv_option_rename) { renameAsk = file to list })
            if (canDelete) add(option(R.string.tv_option_delete) { deleteAsk = file to list })
        }
    }

    private fun openElsewhere(file: OCFile) {
        val ready = client ?: return
        Toast.makeText(this, R.string.tv_downloading, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch { openWithAnotherApp(this@TvActivity, ready, file) }
    }

    private fun favorite(file: OCFile, list: List<OCFile>, on: Boolean) {
        val me = user.orElse(null) ?: return
        val change = change(file, list)
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val result = ToggleFavoriteRemoteOperation(on, file.remotePath).execute(me, this@TvActivity)
                if (result.isSuccess) {
                    storageManager.getFileByPath(file.remotePath)?.let {
                        it.isFavorite = on
                        storageManager.saveFile(it)
                    }
                }
                result.isSuccess
            }
            if (ok) file.isFavorite = on
            done(ok, if (on) R.string.tv_option_favorited else R.string.tv_option_unfavorited, change)
        }
    }

    private fun rename(file: OCFile, list: List<OCFile>, name: String) {
        val change = change(file, list, parentOf(file.remotePath) + name + if (file.isFolder) "/" else "")
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                RenameFileOperation(file.remotePath, name, storageManager).execute(this@TvActivity).isSuccess
            }
            done(ok, R.string.tv_option_renamed, change)
        }
    }

    private fun delete(file: OCFile, list: List<OCFile>) {
        val me = user.orElse(null) ?: return
        val change = change(file, list)
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                RemoveFileOperation(file, false, me, false, this@TvActivity, storageManager).execute(this@TvActivity).isSuccess
            }
            done(ok, R.string.tv_option_deleted, change)
        }
    }

    private fun change(file: OCFile, list: List<OCFile>, renamedTo: String? = null) = Change(
        place = heldIn.takeIf { section == Section.HOME } ?: section,
        path = file.remotePath,
        renamedTo = renamedTo,
        before = list.map { it.remotePath },
        presses = keyPresses
    )

    /* After a change: say so, then show the screen again as it now is, with the remote
       still on that file, or on the next one when it is gone. */
    private fun done(ok: Boolean, said: Int, change: Change) {
        Toast.makeText(this, if (ok) said else R.string.tv_option_failed, Toast.LENGTH_SHORT).show()
        if (!ok) return
        when (section) {
            Section.FILES -> loadFolder(folderPath, change)
            Section.HOME -> loadHome(change)
            else -> show(section, change)
        }
        if (section != Section.HOME) loadHome()
    }

    private fun useAsScreensaver(file: OCFile) {
        val me = user.orElse(null) ?: return
        PhotoFrameChooser.choose(this, PhotoFrame.Use.SCREENSAVER, me, file)
        refreshScreensaverName()
    }

    private fun refreshScreensaverName() {
        val choice = PhotoFrame.choice(this, PhotoFrame.Use.SCREENSAVER)
        screensaverName = choice?.let { it.name.ifEmpty { getString(R.string.tv_all_files) } }
    }

    // endregion

    // region Screens

    @Composable
    private fun Shell() {
        signOutAsk?.let { leaving ->
            TvSignOutDialog(
                name = leaving.accountName,
                othersStay = userAccountManager.allUsers.any { !it.isAnonymous && !it.nameEquals(leaving) },
                onSignOut = {
                    signOutAsk = null
                    signOut(leaving)
                },
                onDismiss = { signOutAsk = null }
            )
        }
        fileOptions?.let { (picked, list) ->
            TvFileOptionsDialog(
                name = picked.fileName.ifEmpty { getString(R.string.tv_all_files) },
                details = tvFileDetails(this, picked),
                options = optionsFor(picked, list),
                onDismiss = { fileOptions = null }
            )
        }
        renameAsk?.let { (picked, list) ->
            TvRenameDialog(
                current = picked.fileName,
                onRename = { name ->
                    renameAsk = null
                    rename(picked, list, name)
                },
                onDismiss = { renameAsk = null }
            )
        }
        deleteAsk?.let { (picked, list) ->
            TvDeleteDialog(
                name = picked.fileName,
                onDelete = {
                    deleteAsk = null
                    delete(picked, list)
                },
                onDismiss = { deleteAsk = null }
            )
        }
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val content = remember { FocusRequester() }
        val here = remember { Section.entries.associateWith { FocusRequester() } }
        // Bumped when a menu item is picked: focus moves into the new screen once it exists.
        var picked by remember { mutableIntStateOf(0) }
        // Bumped when the remote fell out of the screen without being sent (a button that
        // vanished, Back changing screens): it goes back into the screen, not to the menu.
        var rescue by remember { mutableIntStateOf(0) }
        var contentHasFocus by remember { mutableStateOf(false) }
        var lastLeft by remember { mutableLongStateOf(0L) }

        // Back works the way TV apps do: it steps back through the screens to Home, then
        // opens the menu, and only Back from the open menu on Home leaves the app.
        BackHandler {
            when {
                drawer.currentValue == DrawerValue.Open && section == Section.HOME -> finish()
                drawer.currentValue == DrawerValue.Open -> drawer.setValue(DrawerValue.Closed)
                section == Section.HOME -> {
                    // Counts as a deliberate move to the menu, so the screen does not pull focus back.
                    lastLeft = SystemClock.uptimeMillis()
                    runCatching { here.getValue(Section.HOME).requestFocus() }
                }
                section == Section.FILES && folderPath != OCFile.ROOT_PATH -> loadFolder(parentOf(folderPath))
                else -> show(Section.HOME)
            }
        }

        NavigationDrawer(
            drawerState = drawer,
            drawerContent = { _ ->
                // The menu scrolls instead of squashing when the keyboard takes half the screen.
                Box(Modifier.fillMaxHeight().background(TvColors.night), contentAlignment = Alignment.CenterStart) {
                Column(
                    // Coming into the menu always lands on the screen you are on, however far
                    // down the page you were: the item level with you is not where you are.
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                        .selectableGroup()
                        .onFocusChanged { state ->
                            val entering = state.hasFocus && !menuHasFocus
                            menuHasFocus = state.hasFocus
                            if (entering) runCatching { here.getValue(section).requestFocus() }
                        }
                        .focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                ) {
                    Section.entries.forEach { entry ->
                        NavigationDrawerItem(
                            selected = section == entry,
                            onClick = {
                                show(entry)
                                drawer.setValue(DrawerValue.Closed)
                                picked++
                            },
                            colors = tvDrawerColors(),
                            modifier = Modifier.focusRequester(here.getValue(entry)),
                            leadingContent = { Icon(painterResource(entry.icon), contentDescription = null) }
                        ) { Text(stringResource(entry.label), maxLines = 1, softWrap = false) }
                    }
                }
                }
            }
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .tvBackdrop()
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.DirectionLeft && event.type == KeyEventType.KeyDown) lastLeft = SystemClock.uptimeMillis()
                        false
                    }
                    .onFocusChanged { state ->
                        val had = contentHasFocus
                        contentHasFocus = state.hasFocus
                        if (had && !state.hasFocus && SystemClock.uptimeMillis() - lastLeft > LEFT_GRACE_MS) rescue++
                    }
                    .focusRequester(content)
                    .focusRestorer()
                    .focusGroup()
            ) {
                when (section) {
                    Section.HOME -> HomeScreen()
                    Section.PHOTOS -> GridScreen(R.string.tv_photos, library[TvLibrary.Shelf.PHOTOS], TvCardShape.SQUARE) {
                        loadShelf(library, TvLibrary.Shelf.PHOTOS, GRID_SIZE)
                    }
                    Section.VIDEOS -> GridScreen(R.string.tv_videos, library[TvLibrary.Shelf.VIDEOS], TvCardShape.WIDE) {
                        loadShelf(library, TvLibrary.Shelf.VIDEOS, GRID_SIZE)
                    }
                    Section.MUSIC -> GridScreen(R.string.tv_music, library[TvLibrary.Shelf.MUSIC], TvCardShape.SQUARE) {
                        loadShelf(library, TvLibrary.Shelf.MUSIC, GRID_SIZE)
                    }
                    Section.FILES -> FilesScreen()
                    Section.SETTINGS -> SettingsScreen()
                }
            }
        }

        LaunchedEffect(picked, rescue, section) {
            // Wait for the screen to be laid out (asking earlier focused the old screen,
            // which then vanished and threw focus back to the menu), and keep trying while
            // it loads: a screen still loading has nothing to focus yet. Early on this
            // wins over the menu; after that only while the menu is closed, so a menu the
            // person opened themselves is left alone.
            withFrameNanos { }
            withFrameNanos { }
            val started = SystemClock.uptimeMillis()
            // A new list that knows which card the remote belongs on puts it there itself.
            while (landing != null && SystemClock.uptimeMillis() - started < FOCUS_TRY_MS) delay(LANDING_CHECK_MS)
            while (!contentHasFocus && SystemClock.uptimeMillis() - started < FOCUS_TRY_MS) {
                val early = SystemClock.uptimeMillis() - started < FOCUS_FIRM_MS
                if (early || drawer.currentValue == DrawerValue.Closed) {
                    runCatching { content.requestFocus() }
                    if (contentHasFocus && drawer.currentValue == DrawerValue.Open) drawer.setValue(DrawerValue.Closed)
                } else {
                    break
                }
                delay(FOCUS_RETRY_MS)
            }
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Composable
    private fun HomeScreen() {
        // Coming into Home lands on the first row, not on the account bubble above it.
        val rows = remember { FocusRequester() }
        // While the rows are still loading there is nothing in them to land on, and the
        // bubble would take the remote. It waits until every row has finished; then the
        // remote is put on the first row (unless it is already somewhere in the rows).
        val settled = HOME_ROWS.all { home[it] != null && home[it] !is TvLoad.Loading }
        var rowsFocused by remember { mutableStateOf(false) }
        val pressesWhenShown = remember { keyPresses }
        val list = rememberLazyListState()
        val rowFocus = remember { HOME_ROWS.associateWith { FocusRequester() } }
        LaunchedEffect(settled) {
            if (!settled) return@LaunchedEffect
            withFrameNanos { }
            withFrameNanos { }
            // The menu only keeps the remote if someone went there on purpose; while the
            // rows load it is just the one thing on screen that can hold it.
            val untouched = keyPresses == pressesWhenShown
            // Whichever row loaded first took the remote while the others were still loading
            // (a second row could, leaving Home scrolled with the first heading cut off). Nobody
            // has pressed anything yet, so start at the top: the first row that has something.
            val first = HOME_ROWS.firstOrNull { (home[it] as? TvLoad.Done)?.items?.isNotEmpty() == true }
            if (untouched && first != null) {
                // Back to the top first: a row scrolled out of sight is not there to focus.
                list.scrollToItem(0)
                withFrameNanos { }
                runCatching { rowFocus.getValue(first).requestFocus() }
                withFrameNanos { }
                list.scrollToItem(0)
            } else if (!rowsFocused && (!menuHasFocus || untouched)) {
                runCatching { rows.requestFocus() }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .focusProperties { enter = { rows } }
                .focusGroup()
        ) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(TvSpacing.rowGap),
                contentPadding = PaddingValues(top = 27.dp, bottom = 40.dp),
                state = list,
                modifier = Modifier.fillMaxSize().focusRequester(rows).onFocusChanged { rowsFocused = it.hasFocus }
            ) {
                HOME_ROWS.forEach { shelf ->
                    item(key = shelf.name) {
                        TvShelfRow(
                            title = stringResource(rowTitle(shelf)),
                            load = home[shelf] ?: TvLoad.Loading,
                            onOpen = ::open,
                            onRetry = { loadShelf(home, shelf, HOME_ROW_SIZE) },
                            here = rowFocus.getValue(shelf),
                            onHold = { file, list ->
                                heldIn = shelf
                                fileOptions = file to list
                            },
                            landOn = landing?.takeIf { it.place == shelf }?.path,
                            onLanded = { if (landing?.place == shelf) landing = null }
                        )
                    }
                }
            }
            // The account bubble, top right, as on the phone: Up from the first row reaches it.
            user.orElse(null)?.let { me ->
                TvAccountBubble(
                    user = me,
                    client = client,
                    onClick = { accountsOpen = true },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 20.dp, end = 48.dp)
                        .focusProperties { canFocus = settled }
                )
            }
        }
        if (accountsOpen) {
            TvAccountPicker(
                current = user.orElse(null),
                everyone = remember { userAccountManager.allUsers.filter { !it.isAnonymous } },
                client = client,
                onPick = { accountsOpen = false; switchTo(it) },
                onAdd = { accountsOpen = false; addAccount() },
                onDismiss = { accountsOpen = false }
            )
        }
    }

    /* The Home row OK was last held in: the same file can be in two of them. */
    private var heldIn: TvLibrary.Shelf? = null

    private var accountsOpen by mutableStateOf(false)

    /* Whether the remote is in the side menu; Home leaves it there when its rows finish loading. */
    private var menuHasFocus by mutableStateOf(false)

    /* Every remote or keyboard press, counted: Home only moves the remote by itself
       when nobody has pressed anything since Home appeared. */
    private var keyPresses by mutableIntStateOf(0)

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN) keyPresses++
        return super.dispatchKeyEvent(event)
    }

    private fun addAccount() {
        startActivity(Intent(this, TvSetupActivity::class.java).putExtra(TvSetupActivity.EXTRA_ADD_ACCOUNT, true))
    }

    @Composable
    private fun GridScreen(title: Int, load: TvLoad<List<OCFile>>?, shape: TvCardShape, onRetry: () -> Unit) {
        Column(Modifier.fillMaxSize().padding(TvSpacing.screen)) {
            Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 16.dp))
            FileGrid(load ?: TvLoad.Loading, shape, onRetry)
        }
    }

    @Composable
    private fun FileGrid(load: TvLoad<List<OCFile>>, shape: TvCardShape?, onRetry: () -> Unit) {
        when (load) {
            TvLoad.Loading -> TvNote(stringResource(R.string.tv_loading))
            TvLoad.Failed -> Column {
                TvNote(stringResource(R.string.tv_could_not_load))
                TvButton(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(R.string.tv_try_again)) }
            }
            is TvLoad.Done -> if (load.items.isEmpty()) {
                TvNote(stringResource(R.string.tv_nothing_here))
            } else {
                val state = rememberLazyGridState()
                val place = section
                val lander = rememberTvLander(
                    landing?.takeIf { it.place == place }?.path,
                    load.items,
                    isShown = { at -> state.layoutInfo.visibleItemsInfo.any { it.index == at } },
                    scrollTo = { state.scrollToItem(it) },
                    onLanded = { if (landing?.place == place) landing = null }
                )
                LazyVerticalGrid(
                    state = state,
                    columns = GridCells.Adaptive((shape ?: TvCardShape.WIDE).width),
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.cardGap),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.cardGap),
                    contentPadding = PaddingValues(12.dp),
                    modifier = Modifier.fillMaxSize().focusRestorer()
                ) {
                    items(load.items, key = { it.remotePath }) { file ->
                        TvFileCard(
                            file,
                            onClick = { open(file, load.items) },
                            modifier = lander.modifierFor(file.remotePath),
                            shape = shape ?: TvCardShape.WIDE,
                            onLongClick = { fileOptions = file to load.items }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun FilesScreen() {
        Column(Modifier.fillMaxSize().padding(TvSpacing.screen)) {
            val here = if (folderPath == OCFile.ROOT_PATH) {
                stringResource(R.string.tv_all_files)
            } else {
                folderPath.trimEnd('/').substringAfterLast('/')
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
                Text(here, style = MaterialTheme.typography.headlineMedium)
                if (folderWaiting && folder is TvLoad.Done) {
                    TvNote(stringResource(R.string.tv_loading), Modifier.padding(start = 24.dp))
                }
                Spacer(Modifier.weight(1f))
                if (folderPath != OCFile.ROOT_PATH) {
                    val parent = parentOf(folderPath)
                    val parentName = if (parent == OCFile.ROOT_PATH) {
                        stringResource(R.string.tv_all_files)
                    } else {
                        parent.trimEnd('/').substringAfterLast('/')
                    }
                    TvOutlinedButton(onClick = { loadFolder(parent) }) { Text(stringResource(R.string.tv_up, parentName)) }
                }
            }
            // Each folder starts at its own top, not where the last one was scrolled to.
            key(folderPath) {
                FileGrid(folder, TvCardShape.WIDE) { loadFolder(folderPath) }
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        Column(
            Modifier.fillMaxSize().padding(TvSpacing.screen).width(720.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(stringResource(R.string.tv_settings), style = MaterialTheme.typography.headlineMedium)
            val current = user.orElse(null)
            current?.let {
                Text(stringResource(R.string.tv_signed_in_as, it.accountName), style = MaterialTheme.typography.titleMedium)
            }
            val everyone = remember { userAccountManager.allUsers.filter { !it.isAnonymous } }
            if (everyone.size > 1) {
                Text(stringResource(R.string.tv_switch_account), style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    everyone.filter { !it.nameEquals(current) }.forEach { other ->
                        TvOutlinedButton(onClick = { switchTo(other) }) { Text(other.accountName) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val chosen = screensaverName
                Text(
                    if (chosen != null) {
                        stringResource(R.string.frame_tv_setting, chosen)
                    } else {
                        stringResource(R.string.frame_tv_setting_none)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f, fill = false)
                )
                TvOutlinedButton(onClick = { PhotoFrameChooser.openScreensaverSettings(this@TvActivity) }) {
                    Text(stringResource(R.string.frame_tv_open_settings))
                }
            }
            Text(
                stringResource(R.string.tv_privacy),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(0.6f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvButton(onClick = ::addAccount) { Text(stringResource(R.string.tv_add_account)) }
                TvButton(onClick = { startActivity(Intent(this@TvActivity, TvHelpActivity::class.java)) }) {
                    Text(stringResource(R.string.tv_help))
                }
                TvOutlinedButton(onClick = { signOutAsk = user.orElse(null) }, enabled = !signingOut) {
                    Text(stringResource(if (signingOut) R.string.tv_signing_out else R.string.tv_sign_out))
                }
            }
            Text(
                stringResource(R.string.tv_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    /* Removes just this account (the same job the phone app uses), waits for
       it to be gone, then carries on with another account on this TV, or the
       set-up screen when it was the last one. */
    private fun signOut(leaving: com.nextcloud.client.account.User) {
        if (signingOut) return
        signingOut = true
        backgroundJobManager.startAccountRemovalJob(leaving.accountName, false)
        lifecycleScope.launch {
            var waited = 0
            while (waited < 40 && userAccountManager.allUsers.any { it.nameEquals(leaving) }) {
                delay(500)
                waited++
            }
            userAccountManager.allUsers.firstOrNull { !it.isAnonymous && !it.nameEquals(leaving) }
                ?.let { userAccountManager.setCurrentOwnCloudAccount(it) }
            startActivity(
                TvStartActivity.next(this@TvActivity)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            finish()
        }
    }

    /* Another account on this TV: make it the current one and start the TV
       layout over with its files. */
    private fun switchTo(other: com.nextcloud.client.account.User) {
        if (!userAccountManager.setCurrentOwnCloudAccount(other)) return
        startActivity(Intent(this, TvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    // endregion

    companion object {
        private const val TAG = "TvActivity"
        private const val LEFT_GRACE_MS = 600L
        private const val FOLDER_SLOW_MS = 600L
        private const val LANDING_CHECK_MS = 30L
        private const val FOCUS_TRY_MS = 3000L
        private const val FOCUS_FIRM_MS = 800L
        private const val FOCUS_RETRY_MS = 200L
        private const val HOME_ROW_SIZE = 30
        private const val SHELF_RETRY_MS = 2000L
        private const val GRID_SIZE = 300

        private val HOME_ROWS = listOf(
            TvLibrary.Shelf.PHOTOS,
            TvLibrary.Shelf.VIDEOS,
            TvLibrary.Shelf.MUSIC,
            TvLibrary.Shelf.DOCUMENTS,
            TvLibrary.Shelf.FAVORITES
        )

        private fun rowTitle(shelf: TvLibrary.Shelf): Int = when (shelf) {
            TvLibrary.Shelf.PHOTOS -> R.string.tv_recent_photos
            TvLibrary.Shelf.VIDEOS -> R.string.tv_recent_videos
            TvLibrary.Shelf.MUSIC -> R.string.tv_recent_music
            TvLibrary.Shelf.DOCUMENTS -> R.string.tv_recent_documents
            TvLibrary.Shelf.FAVORITES -> R.string.tv_favorites
        }

        private fun parentOf(path: String): String {
            val trimmed = path.trimEnd('/')
            val cut = trimmed.lastIndexOf('/')
            return if (cut <= 0) OCFile.ROOT_PATH else trimmed.substring(0, cut + 1)
        }
    }
}
