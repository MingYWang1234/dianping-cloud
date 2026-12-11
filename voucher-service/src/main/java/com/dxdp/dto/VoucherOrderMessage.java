
package com.dxdp.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 秒杀订单消息 DTO
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VoucherOrderMessage {

    // 订单 ID
    private Long orderId;

    // 用户 ID
    private Long userId;

    // 优惠券 ID
    private Long voucherId;
}
