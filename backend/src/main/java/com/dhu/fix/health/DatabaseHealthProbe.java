package com.dhu.fix.health;

import org.springframework.stereotype.Component;
import javax.sql.DataSource;

/** 借用现有池连接执行 JDBC 驱动校验；不创建连接池、不查询或写入业务表。 */
@Component
public class DatabaseHealthProbe {
    private final DataSource dataSource;
    public DatabaseHealthProbe(DataSource dataSource) { this.dataSource=dataSource; }
    public boolean isReady() {
        try (var connection=dataSource.getConnection()) { return connection.isValid(2); }
        catch (java.sql.SQLException | RuntimeException unavailable) { return false; }
    }
}
