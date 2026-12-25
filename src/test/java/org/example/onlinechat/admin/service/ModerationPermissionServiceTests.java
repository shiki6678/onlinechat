package org.example.onlinechat.admin.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.example.onlinechat.admin.enums.OperatorRole;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModerationPermissionServiceTests {
    private final UserMapper users = mock(UserMapper.class);
    private final BarMapper bars = mock(BarMapper.class);
    private final ModerationPermissionService permissions = new ModerationPermissionService(users, bars);

    @BeforeAll
    static void initMetadata() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "permissionTest");
        assistant.setCurrentNamespace("permissionTest");
        TableInfoHelper.initTableInfo(assistant, User.class);
        TableInfoHelper.initTableInfo(assistant, Bar.class);
    }

    private LoginUser operator(int role, int status) {
        User user = new User();
        user.setUserId(301);
        user.setRole(role);
        user.setStatus(status);
        when(users.selectOne(any())).thenReturn(user);
        return new LoginUser(301, role);
    }

    private void bar(int owner, int status) {
        Bar bar = new Bar();
        bar.setBarId(7);
        bar.setCreateId(owner);
        bar.setStatus(status);
        when(bars.selectById(7)).thenReturn(bar);
    }

    private void denied(ErrorCode expected, Executable action) {
        assertEquals(expected, assertThrows(BusinessException.class, action).getErrorCode());
    }

    @Test
    void adminCanManageGlobally() {
        assertEquals(OperatorRole.ADMIN, permissions.checkAdmin(operator(1, 1)));
    }

    @Test
    void ordinaryAccountCannotManageGlobally() {
        var viewer = operator(0, 1);
        denied(ErrorCode.NO_PERMISSION, () -> permissions.checkAdmin(viewer));
    }

    @Test
    void ownerCanManageOwnActiveBar() {
        var viewer = operator(0, 1);
        bar(301, 1);
        assertEquals(OperatorRole.BAR_OWNER, permissions.checkBarManagePermission(viewer, 7));
        verify(users).selectOne(any());
        verify(bars).selectById(7);
    }

    @ParameterizedTest
    @CsvSource({"302,1", "301,0"})
    void otherBarOrBlockedBarIsForbidden(int owner, int status) {
        var viewer = operator(0, 1);
        bar(owner, status);
        denied(ErrorCode.NO_PERMISSION, () -> permissions.checkBarManagePermission(viewer, 7));
    }

    @ParameterizedTest
    @CsvSource({"302,1", "301,1", "302,0"})
    void adminTakesPrecedenceEvenWhenAlsoOwner(int owner, int status) {
        var viewer = operator(1, 1);
        bar(owner, status);
        assertEquals(OperatorRole.ADMIN, permissions.checkBarManagePermission(viewer, 7));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void missingBarIsNotManageable(int role) {
        var viewer = operator(role, 1);
        denied(ErrorCode.BAR_NOT_FOUND, () -> permissions.checkBarManagePermission(viewer, 7));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void invalidBarIdIsRejectedEvenForAdmin(Integer barId) {
        var viewer = operator(1, 1);
        denied(ErrorCode.REQUEST_INVALID, () -> permissions.checkBarManagePermission(viewer, barId));
        verifyNoInteractions(bars);
    }

    @Test
    void guestRequiresLogin() {
        denied(ErrorCode.AUTH_REQUIRED, () -> permissions.checkAdmin(null));
        verifyNoInteractions(users, bars);
    }

    @Test
    void missingOperatorInvalidatesIdentity() {
        denied(ErrorCode.AUTH_REQUIRED, () -> permissions.checkAdmin(new LoginUser(301, 1)));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void invalidOperatorIdIsRejectedBeforeAnyLookup(Integer userId) {
        denied(ErrorCode.AUTH_REQUIRED,
                () -> permissions.checkBarManagePermission(new LoginUser(userId, 1), 7));
        verifyNoInteractions(users, bars);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {-1, 2})
    void unknownSessionRoleRequiresLogin(Integer role) {
        denied(ErrorCode.AUTH_REQUIRED, () -> permissions.checkAdmin(new LoginUser(301, role)));
    }

    @ParameterizedTest
    @CsvSource({"1,0", "0,1"})
    void staleRoleCannotManageBar(int sessionRole, int databaseRole) {
        operator(databaseRole, 1);
        denied(ErrorCode.AUTH_REQUIRED,
                () -> permissions.checkBarManagePermission(new LoginUser(301, sessionRole), 7));
        verifyNoInteractions(bars);
    }

    @Test
    void bannedAdminCannotManageGlobally() {
        var viewer = operator(1, 0);
        denied(ErrorCode.NO_PERMISSION, () -> permissions.checkAdmin(viewer));
    }
}
