package com.dhu.fix.health;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DatabaseStartupCheck implements ApplicationRunner {
    private final DatabaseHealthProbe database;
    public DatabaseStartupCheck(DatabaseHealthProbe database) {this.database=database;}
    @Override public void run(ApplicationArguments args) {
        if(!database.isReady()) throw new IllegalStateException("数据库连接检查失败，请检查数据源配置及数据库可用性");
    }
}
