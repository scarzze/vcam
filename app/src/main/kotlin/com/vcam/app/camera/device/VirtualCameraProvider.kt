package com.vcam.app.camera.device

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Virtual Camera Provider for Android 14+ (API 34+)
 * 
 * This provider registers the app as a virtual camera service with the system.
 * On Android 14+, this allows the app to appear as a camera device in the system.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class VirtualCameraProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        // Initialization when the provider is created
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?
    ): Cursor? {
        // Virtual cameras are queried through the CameraManager API
        // This provider mainly serves as a registration point
        return null
    }

    override fun getType(uri: Uri): String? {
        return null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        return null
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int {
        return 0
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?
    ): Int {
        return 0
    }

    companion object {
        const val AUTHORITY = "com.vcam.app.camera.virtual"
    }
}
