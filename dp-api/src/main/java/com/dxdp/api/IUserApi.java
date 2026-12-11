package com.dxdp.api;

import com.dxdp.dto.UserDTO;

import java.util.List;

/**
 * 用户服务的 Dubbo 契约：由 user-service 实现，其他服务通过 RPC 调用
 */
public interface IUserApi {

    /**
     * 根据用户 id 查询用户
     */
    UserDTO queryById(Long id);

    /**
     * 根据一批用户 id 批量查询用户
     */
    List<UserDTO> queryByIds(List<Long> ids);
    /**
     * 按 ids 传入的顺序批量查询用户（用于点赞排行榜）
     */
    List<UserDTO> queryByIdsOrdered(List<Long> ids);


}
