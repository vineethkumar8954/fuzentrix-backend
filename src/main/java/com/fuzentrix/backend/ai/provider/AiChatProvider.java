package com.fuzentrix.backend.ai.provider;

import com.fuzentrix.backend.ai.model.AiChatPrompt;
import com.fuzentrix.backend.ai.model.AiProviderResult;

public interface AiChatProvider {

    String providerName();

    AiProviderResult generate(AiChatPrompt prompt);
}
