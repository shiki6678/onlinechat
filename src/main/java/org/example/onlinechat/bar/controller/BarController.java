package org.example.onlinechat.bar.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;
import org.example.onlinechat.bar.service.BarService;
import org.example.onlinechat.bar.service.BarFollowService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.Result;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/bar")
public class BarController {

    private final BarService barService;
    private final BarFollowService barFollowService;

    @PutMapping("/{barId}/follow")
    public Result follow(@PathVariable Integer barId, @AuthenticationPrincipal LoginUser viewer) {
        barFollowService.setFollow(barId, true, viewer);
        return Result.success();
    }

    @DeleteMapping("/{barId}/follow")
    public Result unfollow(@PathVariable Integer barId, @AuthenticationPrincipal LoginUser viewer) {
        barFollowService.setFollow(barId, false, viewer);
        return Result.success();
    }

    @PostMapping("/create")
    public Result createBar
            (@Valid @RequestBody CreateBarDto createBarDto,
             @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(barService.createBar(createBarDto, loginUser.userId()));
    }

    @GetMapping("/list")
    public Result discover(@RequestParam(defaultValue = "1") Integer page,
                           @RequestParam(defaultValue = "hot") String sort,
                           @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(barService.discover(page, sort, viewer));
    }

    @GetMapping("/following")
    public Result following(@RequestParam(defaultValue = "1") Integer page, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(barService.following(page, viewer));
    }

    @GetMapping("/created")
    public Result created(@RequestParam(defaultValue = "1") Integer page, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(barService.created(page, viewer));
    }

    @GetMapping("/{barId}")
    public Result getBarDetail(@PathVariable("barId") Integer barId, @AuthenticationPrincipal LoginUser viewer) {
        return Result.success(barService.getBarDetail(barId, viewer));
    }
}
