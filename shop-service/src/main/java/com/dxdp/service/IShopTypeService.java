package com.dxdp.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.dxdp.dto.Result;
import com.dxdp.entity.ShopType;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @since 2021-12-22
 */
public interface IShopTypeService extends IService<ShopType> {

    Result queryList();
}