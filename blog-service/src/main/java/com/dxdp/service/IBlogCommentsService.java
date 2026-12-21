package com.dxdp.service;

import com.dxdp.dto.Result;
import com.dxdp.entity.BlogComments;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @since 2021-12-22
 */
public interface IBlogCommentsService extends IService<BlogComments> {

    /**
     * 发表评论
     */
    Result saveComment(BlogComments comment);

    /**
     * 查询某篇笔记的评论列表
     */
    Result listComments(Long blogId);
}
