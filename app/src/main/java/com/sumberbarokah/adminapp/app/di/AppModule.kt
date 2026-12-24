package com.sumberbarokah.adminapp.app.di

import com.sumberbarokah.adminapp.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

data class AppFoundationInfo(
    val applicationId: String,
    val versionName: String,
    val versionCode: Int,
)

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppFoundationInfo(): AppFoundationInfo = AppFoundationInfo(
        applicationId = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
    )
}
