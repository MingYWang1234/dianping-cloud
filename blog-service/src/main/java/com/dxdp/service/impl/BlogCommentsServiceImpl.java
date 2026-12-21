package com.dxdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.dxdp.dto.Result;
import com.dxdp.dto.UserDTO;
import com.dxdp.entity.Blog;
import com.dxdp.entity.BlogComments;
import com.dxdp.api.IUserApi;
import org.apache.dubbo.config.annotation.DubboReference;
import com.dxdp.mapper.BlogCommentsMapper;
import com.dxdp.service.IBlogCommentsService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.dxdp.service.IBlogService;
import com.dxdp.utils.UserHolder;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @since 2021-12-22
 */
@Service
public class BlogCommentsServiceImpl extends ServiceImpl<BlogCommentsMapper, BlogComments> implements IBlogCommentsService {

    @Resource
    private IBlogService blogService;
    @DubboReference
    private IUserApi userApi;

    @Override
    public Result saveComment(BlogComments comment) {
        // 校验笔记是否存在
        Blog blog = blogService.getById(comment.getBlogId());
        if (blog == null) {
            return Result.fail("笔记不存在");
        }
        if (StrUtil.isBlank(comment.getContent())) {
            return Result.fail("评论内容不能为空");
        }
        // 补全评论信息
        comment.setUserId(UserHolder.getUser().getId());
        if (comment.getParentId() == null) {
            comment.setParentId(0L);
        }
        if (comment.getAnswerId() == null) {
            comment.setAnswerId(0L);
        }
        comment.setLiked(0);
        save(comment);
        return Result.ok(comment);
    }

    @Override
    public Result listComments(Long blogId) {
        // 查询该笔记下的全部评论，按点赞数降序、时间倒序
        List<BlogComments> comments = query()
                .eq("blog_id", blogId)
                .orderByDesc("liked")
                .orderByDesc("create_time")
                .list();
        if (comments.isEmpty()) {
            return Result.ok();
        }
        // 批量查询评论用户并补充昵称、头像
        List<Long> userIds = comments.stream().map(BlogComments::getUserId).distinct().collect(Collectors.toList());
        Map<Long, UserDTO> userMap = userApi.queryByIds(userIds).stream().collect(Collectors.toMap(UserDTO::getId, user -> user));
        List<Map<String, Object>> result = comments.stream().map(comment -> {
            Map<String, Object> map = BeanUtil.beanToMap(comment);
            UserDTO user = userMap.get(comment.getUserId());
            if (user != null) {
                map.put("name", user.getNickName());
                map.put("icon", user.getIcon());
            }
            return map;
        }).collect(Collectors.toList());
        return Result.ok(result);
    }
}
