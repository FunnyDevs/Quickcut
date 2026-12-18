package com.quickcut.data

import com.quickcut.domain.repository.ActionExecutor
import com.quickcut.domain.repository.AppRepository
import com.quickcut.domain.repository.PlaceRepository
import com.quickcut.domain.repository.AutomationNotifier
import com.quickcut.domain.repository.AutomationRepository
import com.quickcut.domain.repository.AutomationScheduler
import com.quickcut.domain.repository.ScreenRecorder
import com.quickcut.domain.repository.ShortcutRepository
import com.quickcut.domain.repository.TemplateRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataModule {
    @Binds abstract fun shortcuts(impl: DataStoreShortcutRepository): ShortcutRepository
    @Binds abstract fun automations(impl: DataStoreAutomationRepository): AutomationRepository
    @Binds abstract fun templates(impl: StaticTemplateRepository): TemplateRepository
    @Binds abstract fun executor(impl: AndroidActionExecutor): ActionExecutor
    @Binds abstract fun places(impl: AndroidPlaceRepository): PlaceRepository
    @Binds abstract fun apps(impl: AndroidAppRepository): AppRepository
    @Binds abstract fun scheduler(impl: AndroidAutomationScheduler): AutomationScheduler
    @Binds abstract fun recorder(impl: AndroidScreenRecorder): ScreenRecorder
    @Binds abstract fun notifier(impl: AndroidAutomationNotifier): AutomationNotifier
}
