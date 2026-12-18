package com.quickcut.domain.usecase

import com.quickcut.domain.repository.AppRepository
import com.quickcut.domain.repository.AutomationRepository
import com.quickcut.domain.repository.PlaceRepository
import com.quickcut.domain.repository.TemplateRepository
import javax.inject.Inject

class ObserveAutomations @Inject constructor(private val repository: AutomationRepository) {
    operator fun invoke() = repository.automations
}

class GetLaunchableApps @Inject constructor(private val repository: AppRepository) {
    suspend operator fun invoke() = repository.launchableApps()
}

class FindPlaces @Inject constructor(private val repository: PlaceRepository) {
    suspend fun byName(query: String) = if (query.isBlank()) emptyList() else repository.search(query)
    suspend fun current() = repository.current()
}

class GetTemplates @Inject constructor(private val repository: TemplateRepository) {
    operator fun invoke() = repository.templates()
}
