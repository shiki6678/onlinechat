package org.example.onlinechat.admin.service;

import org.example.onlinechat.admin.enums.ModerationActionType;
import org.example.onlinechat.admin.enums.OperatorRole;
import org.example.onlinechat.admin.mapper.ModerationLogMapper;
import org.example.onlinechat.admin.pojo.dto.ModerationLogDto;
import org.example.onlinechat.admin.pojo.entity.ModerationLog;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.example.onlinechat.admin.enums.ModerationActionType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModerationLogServiceTests {
    private final ModerationLogMapper mapper = mock(ModerationLogMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private final ModerationLogService service = new ModerationLogService(mapper, json);

    private ModerationLogDto.ModerationLogDtoBuilder post() {
        return ModerationLogDto.builder().operatorId(3).operatorRole(OperatorRole.BAR_OWNER)
                .actionType(BLOCK_POST).targetId(151L).barId(7L).reason("违规内容");
    }

    private ModerationLog save(ModerationLogDto dto) {
        when(mapper.insert(any(ModerationLog.class))).thenReturn(1);
        service.recordLog(dto);
        var log = ArgumentCaptor.forClass(ModerationLog.class);
        verify(mapper).insert(log.capture());
        return log.getValue();
    }

    private void reject(ModerationLogDto dto) {
        // 模拟正常可写的数据库，不能依赖 Mockito 默认返回 0 来拒绝非法参数。
        when(mapper.insert(any(ModerationLog.class))).thenReturn(1);
        var ex = assertThrows(BusinessException.class, () -> service.recordLog(dto));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        verifyNoInteractions(mapper);
    }

    @ParameterizedTest
    @CsvSource({
            "FORCE_LOGOUT,5,1,",
            "BAN_USER,1,1,", "UNBAN_USER,2,1,", "ADD_BAR_BLACKLIST,3,1,301", "REMOVE_BAR_BLACKLIST,4,1,301",
            "UPDATE_BAR,11,2,301", "BLOCK_BAR,12,2,301", "RESTORE_BAR,13,2,301",
            "BLOCK_POST,23,3,301", "RESTORE_POST,24,3,301", "BLOCK_COMMENT,31,4,301", "RESTORE_COMMENT,32,4,301"
    })
    void mapsDatabaseCodesAndScope(ModerationActionType action, int code, int target, Long barId) {
        var log = save(post().operatorRole(OperatorRole.ADMIN).actionType(action)
                .targetId(301L).barId(barId).build());
        assertEquals(3, log.getOperatorId());
        assertEquals(2, log.getOperatorRole());
        assertEquals(code, log.getActionType());
        assertEquals(target, log.getTargetType());
        assertEquals(301L, log.getTargetId());
        assertEquals(barId, log.getBarId());
        assertNull(log.getBeforeValue());
        assertNull(log.getAfterValue());
    }

    @Test
    void serializesDistinctSnapshotsAndAcceptsMaxLengthReason() {
        var before = Map.of("moderationStatus", 1);
        var after = Map.of("moderationStatus", 0);
        String reason = "字".repeat(500);
        var log = save(post().beforeValue(before).afterValue(after).reason(reason).build());
        assertEquals(1, log.getOperatorRole());
        assertEquals(reason, log.getReason());
        assertEquals(json.valueToTree(before), json.readTree(log.getBeforeValue()));
        assertEquals(json.valueToTree(after), json.readTree(log.getAfterValue()));
    }

    @Test
    void reasonIsOptional() {
        assertNull(save(post().reason(null).build()).getReason());
    }

    @Test
    void rejectsNullDto() {
        reject(null);
    }

    @Test
    void rejectsMissingRoleActionAndLongReason() {
        reject(post().operatorRole(null).build());
        reject(post().actionType(null).build());
        reject(post().reason("字".repeat(501)).build());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void rejectsInvalidIdentifiers(Integer id) {
        Long value = id == null ? null : id.longValue();
        reject(post().operatorId(id).build());
        reject(post().targetId(value).build());
        reject(post().barId(value).build());
    }

    @ParameterizedTest
    @EnumSource(value = ModerationActionType.class, names = {"BAN_USER", "UNBAN_USER", "FORCE_LOGOUT"})
    void globalActionsCannotCarryBarId(ModerationActionType action) {
        reject(post().operatorRole(OperatorRole.ADMIN).actionType(action).build());
        reject(post().operatorRole(OperatorRole.BAR_OWNER).actionType(action).barId(null).build());
    }

    @ParameterizedTest
    @EnumSource(value = ModerationActionType.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"BAN_USER", "UNBAN_USER", "FORCE_LOGOUT"})
    void scopedActionsRequireBarId(ModerationActionType action) {
        reject(post().operatorRole(OperatorRole.ADMIN).actionType(action).barId(null).build());
    }

    @ParameterizedTest
    @EnumSource(value = ModerationActionType.class, names = {"UPDATE_BAR", "BLOCK_BAR", "RESTORE_BAR"})
    void barTargetMustMatchScope(ModerationActionType action) {
        reject(post().operatorRole(OperatorRole.ADMIN).actionType(action).build());
    }

    @Test
    void serializationFailureStopsInsert() {
        Object broken = new Object() {
            public int getStatus() { throw new IllegalStateException("snapshot unavailable"); }
        };
        assertThrows(JacksonException.class, () -> service.recordLog(post().afterValue(broken).build()));
        verifyNoInteractions(mapper);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void insertMustAffectExactlyOneRow(int rows) {
        when(mapper.insert(any(ModerationLog.class))).thenReturn(rows);
        var ex = assertThrows(BusinessException.class, () -> service.recordLog(post().build()));
        assertEquals(ErrorCode.CREATE_FAILED, ex.getErrorCode());
    }
}
