package org.example.onlinechat.search.controller;

import lombok.RequiredArgsConstructor;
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
    public Result postSearchController(@RequestParam String keyword,
                                       @RequestParam(defaultValue = "1") Integer page) {
        return Result.success(searchService.getPostSearch(keyword, page));
    }

    @GetMapping("/bar")
    public Result barSearchController(@RequestParam String keyword,
                                      @RequestParam(defaultValue = "1") Integer page) {
        return Result.success(searchService.getBarSearch(keyword, page));
    }

    @GetMapping("/user")
    public Result userSearchController(@RequestParam String keyword,
                                       @RequestParam(defaultValue = "1") Integer page) {
        return Result.success(searchService.getUserSearch(keyword, page));
    }
}
