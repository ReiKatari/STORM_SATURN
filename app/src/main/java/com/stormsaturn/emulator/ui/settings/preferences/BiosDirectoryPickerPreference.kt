package com.stormsaturn.emulator.ui.settings.preferences

import android.content.Context
import android.content.res.ColorStateList
import android.net.Uri
import android.util.AttributeSet
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isGone
import androidx.core.widget.ImageViewCompat
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.common.Permission
import com.stormsaturn.emulator.domain.model.ConfigurationDirResult
import com.stormsaturn.emulator.domain.model.ConsoleType
import com.stormsaturn.emulator.ui.settings.FileStatusPopup
import java.io.File

class BiosDirectoryPickerPreference(context: Context, attrs: AttributeSet?) : StoragePickerPreference(context, attrs) {
    interface BiosDirectoryValidator {
        fun getBiosDirectoryValidationResult(consoleType: ConsoleType, directory: Uri?): ConfigurationDirResult
    }

    init {
        widgetLayoutResource = R.layout.preference_directory_picker_status
        selectionType = SelectionType.DIRECTORY
        permissions = Permission.READ_WRITE
        persistPermissions = true
    }

    private val consoleType: ConsoleType = ConsoleType.SATURN
    private var biosDirectoryValidator: BiosDirectoryValidator? = null
    private var currentValidationResult: ConfigurationDirResult? = null

    private var imageViewStatus: ImageView? = null
    private var buttonResetDefault: ImageView? = null

    override fun onDirectoryPicked(uri: Uri?) {
        super.onDirectoryPicked(uri)
        if (uri == null) return
        validateDirectory(uri)
    }

    override fun onDependencyChanged(dependency: Preference, disableDependent: Boolean) {
        super.onDependencyChanged(dependency, disableDependent)
        imageViewStatus?.isGone = disableDependent
        buttonResetDefault?.isGone = disableDependent
    }

    fun setBiosDirectoryValidator(validator: BiosDirectoryValidator) {
        biosDirectoryValidator = validator
        validateDirectory(getPersistedStringSet(emptySet()).firstOrNull()?.toUri())
    }

    private fun validateDirectory(uri: Uri?) {
        if (!isEnabled) {
            imageViewStatus?.isGone = true
            buttonResetDefault?.isGone = true
            return
        }

        imageViewStatus?.isGone = false
        buttonResetDefault?.isGone = false
        currentValidationResult = biosDirectoryValidator?.getBiosDirectoryValidationResult(consoleType, uri)
        updateStatusView()
    }

    override fun initAttributes(attrs: AttributeSet?) = Unit

    override fun onAttached() {
        super.onAttached()
        val persisted = getPersistedStringSet(emptySet()).firstOrNull()
        val defaultDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "bios")
        if (persisted == null || persisted.contains("data/user/0")) {
            defaultDir.mkdirs()
            val defaultUri = Uri.fromFile(defaultDir)
            persistStringSet(setOf(defaultUri.toString()))
            summary = defaultDir.absolutePath
            validateDirectory(defaultUri)
        } else {
            val uri = persisted.toUri()
            val rawPath = com.stormsaturn.emulator.utils.FileUtils.getAbsolutePathFromSAFUri(context, uri) ?: uri.path ?: persisted
            summary = Uri.decode(rawPath)
            validateDirectory(uri)
        }
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)

        imageViewStatus = holder.findViewById(R.id.imageViewStatus) as? ImageView
        buttonResetDefault = holder.findViewById(R.id.buttonResetDefault) as? ImageView

        buttonResetDefault?.setOnClickListener {
            val defaultDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "bios").apply { mkdirs() }
            val defaultUri = Uri.fromFile(defaultDir)
            onDirectoryPicked(defaultUri)
            summary = defaultDir.absolutePath
        }

        imageViewStatus?.setOnClickListener {
            val result = currentValidationResult ?: return@setOnClickListener
            FileStatusPopup(context, result.fileResults).showAt(it)
        }

        updateStatusView()
    }

    private fun updateStatusView() {
        val statusImage = imageViewStatus ?: return
        val status = currentValidationResult?.status ?: return
        val (iconRes, tintRes) = when (status) {
            ConfigurationDirResult.Status.VALID -> R.drawable.ic_completed to R.color.colorPrimary
            ConfigurationDirResult.Status.INVALID,
            ConfigurationDirResult.Status.UNSET -> R.drawable.ic_status_warn to R.color.colorSecondary
        }
        statusImage.setImageResource(iconRes)
        ImageViewCompat.setImageTintList(
            statusImage,
            ColorStateList.valueOf(ContextCompat.getColor(context, tintRes)),
        )
    }
}
