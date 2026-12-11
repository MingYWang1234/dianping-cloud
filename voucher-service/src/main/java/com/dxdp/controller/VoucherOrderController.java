package com.dxdp.controller;


import com.dxdp.dto.Result;
import com.dxdp.entity.VoucherOrder;
import com.dxdp.service.IVoucherOrderService;
import com.dxdp.utils.UserHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @since 2021-12-22
 */
@RestController
@RequestMapping("/voucher-order")
public class VoucherOrderController {

    @Autowired
    private IVoucherOrderService voucherOrderService;
    @PostMapping("seckill/{id}")
    public Result seckillVoucher(@PathVariable("id") Long voucherId) {
        return voucherOrderService.seckillVoucher(voucherId);
    }

    /**
     * 查询订单状态：供前端异步下单后轮询。
     * 只允许查自己的订单（user_id 条件防越权）；订单尚未被 MQ 消费落库时返回 data=null。
     */
    @GetMapping("/{orderId}")
    public Result queryOrder(@PathVariable("orderId") Long orderId) {
        Long userId = UserHolder.getUser().getId();
        VoucherOrder order = voucherOrderService.query()
                .eq("id", orderId)
                .eq("user_id", userId)
                .one();
        return Result.ok(order);
    }
}
