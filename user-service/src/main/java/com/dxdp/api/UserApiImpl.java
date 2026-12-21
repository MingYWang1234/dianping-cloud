package com.dxdp.api;

import cn.hutool.core.bean.BeanUtil;
import com.dxdp.dto.UserDTO;
import com.dxdp.entity.User;
import com.dxdp.service.IUserService;
import org.apache.dubbo.config.annotation.DubboService;

import javax.annotation.Resource;
import java.util.List;
import java.util.stream.Collectors;

/**
 * IUserApi 的提供方：把用户查询能力通过 Dubbo 暴露给其他服务
 */
@DubboService
public class UserApiImpl implements IUserApi {

    @Resource
    private IUserService userService;

    @Override
    public UserDTO queryById(Long id) {
        User user = userService.getById(id);
        return user == null ? null : BeanUtil.copyProperties(user, UserDTO.class);
    }

    @Override
    public List<UserDTO> queryByIds(List<Long> ids) {
        List<User> users = userService.listByIds(ids);
        return users.stream()
                .map(u -> BeanUtil.copyProperties(u, UserDTO.class))
                .collect(Collectors.toList());
    }
    @Override
    public List<UserDTO> queryByIdsOrdered(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        String idStr = cn.hutool.core.util.StrUtil.join(",", ids);
        return userService.query()
                .in("id", ids).last("ORDER BY FIELD(id," + idStr + ")").list()
                .stream()
                .map(u -> BeanUtil.copyProperties(u, UserDTO.class))
                .collect(Collectors.toList());
    }

}
