package com.fuzentrix.backend.repository;

import com.fuzentrix.backend.entity.CodingLanguage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CodingLanguageRepository extends JpaRepository<CodingLanguage, Long> {
    List<CodingLanguage> findAllByActiveTrue();
    Optional<CodingLanguage> findByIdentifier(String identifier);
}
