package org.example.onlinechat.notification.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.notification.service.NotificationInboxService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/notification")
public class NotificationController {
    private final NotificationInboxService inbox;

    @GetMapping
    public Result list(@RequestParam(defaultValue = "1") Integer page,
                       @RequestParam(defaultValue = "all") String category,
                       @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(inbox.list(viewer, page, category));
    }

    @GetMapping("/unread-count")
    public Result unreadCount(@AuthenticationPrincipal LoginUser viewer) {
        return Result.success(inbox.unreadCount(viewer));
    }

    @PutMapping("/{notificationId}/read")
    public Result markRead(@PathVariable Long notificationId, @AuthenticationPrincipal LoginUser viewer) {
        inbox.markRead(viewer, notificationId);
        return Result.success();
    }

    @PutMapping("/read-all")
    public Result markAllRead(@AuthenticationPrincipal LoginUser viewer) {
        inbox.markAllRead(viewer);
        return Result.success();
    }
}
