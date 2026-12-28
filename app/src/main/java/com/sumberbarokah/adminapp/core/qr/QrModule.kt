package com.sumberbarokah.adminapp.core.qr

import com.sumberbarokah.adminapp.domain.usecase.qr.ParseQrRequestUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object QrModule {

    @Provides
    @Singleton
    fun provideQrClock(): QrClock = QrClock { System.currentTimeMillis() }

    @Provides
    @Singleton
    fun provideLaundryQrParser(clock: QrClock): LaundryQrParser = LaundryQrParser(clock)

    @Provides
    @Singleton
    fun providePosLegacyQrParser(clock: QrClock): PosLegacyQrParser = PosLegacyQrParser(clock)

    @Provides
    @Singleton
    fun provideMultiProductQrParser(
        laundryQrParser: LaundryQrParser,
        posLegacyQrParser: PosLegacyQrParser,
    ): MultiProductQrParser = MultiProductQrParser(
        laundryParser = laundryQrParser,
        posLegacyParser = posLegacyQrParser,
    )

    @Provides
    fun provideParseQrRequestUseCase(
        multiProductQrParser: MultiProductQrParser,
    ): ParseQrRequestUseCase = ParseQrRequestUseCase(multiProductQrParser)
}
