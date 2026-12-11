package com.dxdp.service;

import com.dxdp.dto.Result;
import com.dxdp.entity.Follow;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @since 2021-12-22
 */
public interface IFollowService extends IService<Follow> {

    Result follow(Long followUserId, Boolean isFollow);

    Result followOrNot(Long followUserId);

    Result commonFollow(Long id);

}
