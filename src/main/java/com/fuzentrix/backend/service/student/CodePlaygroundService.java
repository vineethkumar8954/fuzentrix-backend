package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.request.student.CreatePlaygroundRequest;
import com.fuzentrix.backend.dto.request.student.SavePlaygroundRequest;
import com.fuzentrix.backend.dto.response.student.CodePlaygroundResponse;
import com.fuzentrix.backend.entity.CodePlayground;
import com.fuzentrix.backend.entity.CodingLanguage;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CodePlaygroundRepository;
import com.fuzentrix.backend.repository.CodingLanguageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CodePlaygroundService {

    private final CodePlaygroundRepository playgroundRepository;
    private final CodingLanguageRepository languageRepository;

    @Transactional(readOnly = true)
    public List<CodePlaygroundResponse> list(UUID userId) {
        return playgroundRepository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CodePlaygroundResponse create(UUID userId, CreatePlaygroundRequest request) {
        CodingLanguage language = requireLanguage(request.getLanguageId());
        CodePlayground playground = CodePlayground.builder()
                .userId(userId)
                .name(request.getName())
                .languageId(language.getId())
                .code("")
                .build();
        return toResponse(playgroundRepository.save(playground), language);
    }

    @Transactional(readOnly = true)
    public CodePlaygroundResponse get(UUID userId, Long id) {
        return toResponse(requireOwned(id, userId));
    }

    @Transactional
    public CodePlaygroundResponse save(UUID userId, Long id, SavePlaygroundRequest request) {
        CodePlayground playground = requireOwned(id, userId);
        playground.setName(request.getName());
        playground.setCode(request.getCode());
        return toResponse(playgroundRepository.save(playground));
    }

    @Transactional
    public void delete(UUID userId, Long id) {
        CodePlayground playground = requireOwned(id, userId);
        playgroundRepository.delete(playground);
    }

    private CodePlayground requireOwned(Long id, UUID userId) {
        return playgroundRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Playground not found"));
    }

    private CodingLanguage requireLanguage(Long languageId) {
        return languageRepository.findById(languageId)
                .orElseThrow(() -> new ResourceNotFoundException("Language not found"));
    }

    private CodePlaygroundResponse toResponse(CodePlayground playground) {
        CodingLanguage language = requireLanguage(playground.getLanguageId());
        return toResponse(playground, language);
    }

    private CodePlaygroundResponse toResponse(CodePlayground playground, CodingLanguage language) {
        return CodePlaygroundResponse.builder()
                .id(playground.getId())
                .name(playground.getName())
                .languageId(language.getId())
                .languageName(language.getName())
                .languageIdentifier(language.getIdentifier())
                .fileExtension(language.getFileExtension())
                .code(playground.getCode())
                .createdAt(playground.getCreatedAt())
                .updatedAt(playground.getUpdatedAt())
                .build();
    }
}
