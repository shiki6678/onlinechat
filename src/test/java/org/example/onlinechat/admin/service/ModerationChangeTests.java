package org.example.onlinechat.admin.service;

import jakarta.validation.Validation;
import org.example.onlinechat.admin.enums.OperatorRole;
import org.example.onlinechat.admin.pojo.dto.ModerationStatusDto;
import org.example.onlinechat.admin.pojo.dto.UpdateBarDto;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;
import static org.junit.jupiter.api.Assertions.*;

class ModerationChangeTests {
    @Test
    void validatesInputAndReusesBarConstraints() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (Integer value : new Integer[]{null, -1, 2}) {
                var dto = new ModerationStatusDto(value, null);
                assertFalse(validator.validate(dto).isEmpty());
                assertThrows(BusinessException.class, () -> ModerationChange.validate(1, dto));
            }
            assertTrue(validator.validate(new ModerationStatusDto(0, "x".repeat(500))).isEmpty());
            assertFalse(validator.validate(new ModerationStatusDto(1, "x".repeat(501))).isEmpty());
            var profile = new UpdateBarDto();
            profile.setBarName(" ");
            profile.setBarBio("x".repeat(101));
            assertEquals(2, validator.validate(profile).size());
        }
    }

    @Test
    void statusLogsUseServerIdentityAndCorrectField() {
        var change = new ModerationChange(new LoginUser(5, 1), OperatorRole.ADMIN, 7);
        var block = new ModerationStatusDto(0, "reason");
        var log = change.statusLog(12, 1, block, BLOCK_POST);
        assertEquals(5, log.getOperatorId());
        assertEquals(7L, log.getBarId());
        assertEquals(Map.of("moderationStatus", 0), log.getAfterValue());
        assertEquals(Map.of("status", 1), change.statusLog(7, 1, block, BLOCK_BAR).getBeforeValue());
        assertThrows(BusinessException.class, () -> ModerationChange.requireUpdate(0));
    }
}
