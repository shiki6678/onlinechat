package org.example.onlinechat.search.controller;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.example.onlinechat.common.Result;
import org.example.onlinechat.search.service.SearchService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/search")
@RequiredArgsConstructor
public class SearchController {
    private final SearchService searchService;
    @GetMapping("/post")
    public Result postSearchController(@AuthenticationPrincipal LoginUser loginUser, @RequestParam String keyword,
                                       @RequestParam(defaultValue = "1") Integer page) {
        return Result.success(searchService.getPostSearch(keyword, page, loginUser));
    }

    @GetMapping("/bar")
    public Result barSearchController(@AuthenticationPrincipal LoginUser viewer, @RequestParam String keyword,
                                      @RequestParam(defaultValue = "1") Integer page) {
        return Result.success(searchService.getBarSearch(keyword, page, viewer));
    }

    @GetMapping("/user")
    public Result userSearchController(@RequestParam String keyword,
                                       @RequestParam(defaultValue = "1") Integer page) {
        return Result.success(searchService.getUserSearch(keyword, page));
    }
}
