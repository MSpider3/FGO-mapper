package io.github.fgomapper.ui.recordings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fgomapper.record.SavedRecording
import io.github.fgomapper.record.savedRecordings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class RecordingsViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    val recordings = MutableStateFlow<List<SavedRecording>>(emptyList())

    /** How many of a delete failed. */
    val deleteFailed = MutableSharedFlow<Int>(extraBufferCapacity = 2)

    fun refresh() = viewModelScope.launch(Dispatchers.IO) {
        recordings.value = try {
            savedRecordings(context)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "can't list recordings")
            emptyList()
        }
    }

    fun delete(uris: Collection<Uri>) = viewModelScope.launch(Dispatchers.IO) {
        // shortcut: no RecoverableSecurityException flow, so files from before a reinstall (not ours
        // any more on 30+) only report a failure; add MediaStore.createDeleteRequest if that bites.
        val failed = uris.count { uri ->
            try {
                context.contentResolver.delete(uri, null, null) == 0
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "can't delete %s", uri)
                true
            }
        }
        if (failed > 0) deleteFailed.emit(failed)
        refresh()
    }

    private companion object {
        const val TAG = "FgoMapper/Record"
    }
}
