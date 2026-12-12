package com.dhu.fix.modules.dispatch.spi;

import com.dhu.fix.modules.evaluation.contracts.EvaluationQueryService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.OptionalInt;

/**
 * 对接 M4 EvaluationQueryService 的质量分适配器。M4 未接入时返回空，由评分逻辑使用默认 80 分。
 */
@Component
public class EvaluationQualityScoreAdapter implements QualityScorePort {

    private final ObjectProvider<EvaluationQueryService> provider;

    public EvaluationQualityScoreAdapter(ObjectProvider<EvaluationQueryService> provider) {
        this.provider = provider;
    }

    @Override
    public OptionalInt workerQuality(long workerId) {
        EvaluationQueryService service = provider.getIfAvailable();
        if (service == null) {
            return OptionalInt.empty();
        }
        OptionalInt value = service.workerQuality(workerId);
        return value == null ? OptionalInt.empty() : value;
    }
}
