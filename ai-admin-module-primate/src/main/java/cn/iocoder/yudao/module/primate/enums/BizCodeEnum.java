package cn.iocoder.yudao.module.primate.enums;

/** Registered business domains; add ecommerce here when its independent administration is enabled. */
public enum BizCodeEnum { PRIMATE("primate"), ECOMMERCE("ecommerce");
    private final String code; BizCodeEnum(String code) { this.code = code; } public String getCode() { return code; }
}
