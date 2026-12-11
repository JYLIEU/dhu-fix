package com.dhu.fix.modules.system.dto;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.AssertTrue;
import java.nio.charset.StandardCharsets;

public record RegisterRequest(
        @NotNull(message="用户名不能为空") @Pattern(regexp="(?Us).*\\S.*", message="用户名不能为空")
        @Size(max=64, message="用户名不能超过64个字符") String username,
        @NotNull(message="密码不能为空") @Pattern(regexp="(?Us).*\\S.*", message="密码不能为空")
        @Size(min=8, message="密码至少8个字符") String password,
        @NotNull(message="显示名称不能为空") @Pattern(regexp="(?Us).*\\S.*", message="显示名称不能为空")
        @Size(max=100, message="显示名称不能超过100个字符") String displayName) {
    @AssertTrue(message="密码UTF-8编码长度不能超过72字节")
    @JsonIgnore
    public boolean isPasswordWithinUtf8Limit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
