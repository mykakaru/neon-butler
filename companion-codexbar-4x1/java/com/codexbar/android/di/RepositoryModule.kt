package com.codexbar.android.di

import android.content.Context
import com.codexbar.android.core.data.ClaudeRepositoryImpl
import com.codexbar.android.core.data.CodexRepositoryImpl
import com.codexbar.android.core.data.GeminiRepositoryImpl
import com.codexbar.android.core.domain.repository.QuotaRepository
import com.codexbar.android.core.network.claude.ClaudeApiService
import com.codexbar.android.core.network.claude.ClaudeTokenRefreshService
import com.codexbar.android.core.network.codex.CodexApiService
import com.codexbar.android.core.network.codex.CodexTokenRefreshService
import com.codexbar.android.core.network.gemini.GeminiApiService
import com.codexbar.android.core.network.gemini.GeminiTokenRefreshService
import com.codexbar.android.core.security.EncryptedPrefsManager
import com.codexbar.android.core.widget.WidgetPrefsManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ClaudeRepository

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CodexRepository

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GeminiRepository

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    @Provides
    @Singleton
    @ClaudeRepository
    fun provideClaudeRepository(
        agy: com.codexbar.android.core.data.AgyQuotaReader,
        widget: WidgetPrefsManager,
        apiService: ClaudeApiService,
        tokenRefreshService: ClaudeTokenRefreshService,
        prefsManager: EncryptedPrefsManager
    ): QuotaRepository = ClaudeRepositoryImpl(agy, widget, apiService, tokenRefreshService, prefsManager)

    @Provides
    @Singleton
    @CodexRepository
    fun provideCodexRepository(
        apiService: CodexApiService,
        tokenRefreshService: CodexTokenRefreshService,
        prefsManager: EncryptedPrefsManager
    ): QuotaRepository = CodexRepositoryImpl(apiService, tokenRefreshService, prefsManager)

    @Provides
    @Singleton
    @GeminiRepository
    fun provideGeminiRepository(
        agy: com.codexbar.android.core.data.AgyQuotaReader,
        apiService: GeminiApiService,
        tokenRefreshService: GeminiTokenRefreshService,
        prefsManager: EncryptedPrefsManager,
        widgetPrefsManager: WidgetPrefsManager
    ): QuotaRepository = GeminiRepositoryImpl(agy, apiService, tokenRefreshService, prefsManager, widgetPrefsManager)
}
