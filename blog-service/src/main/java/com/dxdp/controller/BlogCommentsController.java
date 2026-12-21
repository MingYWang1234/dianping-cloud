package com.dxdp.controller;


import com.dxdp.dto.Result;
import com.dxdp.entity.BlogComments;
import com.dxdp.service.IBlogCommentsService;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/blog-comments")
public class BlogCommentsController {

    @Resource
    private IBlogCommentsService blogCommentsService;

    /**
     * 发表评论
     */
    @PostMapping
    public Result saveComment(@RequestBody BlogComments comment) {
        return blogCommentsService.saveComment(comment);
    }

    /**
     * 查询某篇笔记的评论列表
     */
    @GetMapping("/list/{blogId}")
    public Result listComments(@PathVariable("blogId") Long blogId) {
        return blogCommentsService.listComments(blogId);
    }
}
