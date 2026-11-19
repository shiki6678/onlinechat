package org.example.onlinechat.bar.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;
import org.example.onlinechat.bar.service.BarService;
import org.example.onlinechat.common.Result;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/bar")
public class BarController {

    private final BarService barService;

    @PostMapping("/create")
    public Result createBar
            (@Valid @RequestBody CreateBarDto createBarDto,
             @RequestAttribute("userid") Integer userid) {
        return Result.success(barService.createBar(createBarDto, userid));
    }

    @GetMapping("/{barId}")
    public Result getBarDetail(@PathVariable("barId") Integer barId) {
        return Result.success(barService.getBarDetail(barId));
    }
}
