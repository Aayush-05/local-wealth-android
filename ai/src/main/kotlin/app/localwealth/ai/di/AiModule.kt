package app.localwealth.ai.di

import app.localwealth.ai.AiFallbackExtractor
import app.localwealth.ai.LlmEngine
import app.localwealth.ai.OnDeviceEmbedder
import app.localwealth.ai.OnDeviceLlm
import app.localwealth.core.data.TextEmbedder
import app.localwealth.core.data.FallbackExtractor
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AiModule {
    @Binds abstract fun llm(impl: OnDeviceLlm): LlmEngine
    @Binds abstract fun fallback(impl: AiFallbackExtractor): FallbackExtractor
    @Binds abstract fun embedder(impl: OnDeviceEmbedder): TextEmbedder
}
