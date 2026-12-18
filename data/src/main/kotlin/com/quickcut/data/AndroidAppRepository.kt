package com.quickcut.data

import android.content.Context
import android.content.Intent
import com.quickcut.domain.model.InstalledApp
import com.quickcut.domain.repository.AppRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class AndroidAppRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : AppRepository {
    override suspend fun launchableApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val packages = context.packageManager
        val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packages.queryIntentActivities(launchers, 0)
            .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(packages).toString()) }
            .distinctBy { it.id }
            .sortedBy { it.label.lowercase() }
    }
}
