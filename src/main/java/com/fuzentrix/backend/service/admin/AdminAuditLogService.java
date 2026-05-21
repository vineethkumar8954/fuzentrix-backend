package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.entity.AdminAuditLog;
import com.fuzentrix.backend.repository.AdminAuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuditLogService {

    private final AdminAuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(
        UUID actorId,
        String action,
        String targetType,
        String targetId,
        Map<String, Object> metadata,
        Map<String, Object> beforeData,
        Map<String, Object> afterData,
        String ipAddress
    ) {
        AdminAuditLog entry = AdminAuditLog.builder()
            .actorId(actorId)
            .action(action)
            .targetType(targetType)
            .targetId(targetId)
            .metadata(metadata)
            .beforeData(beforeData)
            .afterData(afterData)
            .ipAddress(ipAddress)
            .build();
        auditLogRepository.save(entry);
        log.debug("Audit: actor={} action={} target={}/{}", actorId, action, targetType, targetId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(
        UUID actorId,
        String action,
        String targetType,
        String targetId,
        Map<String, Object> metadata,
        String ipAddress
    ) {
        log(actorId, action, targetType, targetId, metadata, null, null, ipAddress);
    }
}
