package com.template.batch.job.trade.export;

import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.dao.master.TradeDao;
import com.template.batch.entity.master.Trade;
import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.TradeFileProperties;
import com.template.batch.job.trade.TradeHistorySummarizer;
import com.template.batch.job.trade.file.TradeDetail;
import com.template.batch.job.trade.file.TradeFileCodec;
import com.template.batch.listener.TemplateJobListener;
import com.template.batch.listener.TemplateStepListener;
import com.template.batch.listener.history.BatchHistoryJobListener;
import lombok.RequiredArgsConstructor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.batch.MyBatisCursorItemReader;
import org.mybatis.spring.batch.builder.MyBatisCursorItemReaderBuilder;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.JobBuilderFactory;
import org.springframework.batch.core.configuration.annotation.StepBuilderFactory;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * 거래내역 일마감 파일 추출 Job (DB → File).
 * - PrepareStep: 건수·합계·전체 파일 수 계산, 이전 결과 백업
 * - WriteStep  : TRADE(거래번호 순) → TRADE_{일자}_{순번}.dat.tmp (파일당 5000건)
 * - FinishStep : 파일 수·F 합계 대조 후 .dat 로 이름 변경 — 받는 쪽은 .dat 만 가져가므로 쓰는 중 파일을 보지 않는다
 */
@Configuration
@RequiredArgsConstructor
public class TradeExportJobConfig {

  public static final String JOB_NAME = "tradeExportJob";
  public static final String PREPARE_STEP = "tradeExportPrepareStep";
  public static final String WRITE_STEP = "tradeExportWriteStep";
  public static final String FINISH_STEP = "tradeExportFinishStep";
  /** 파일당 건수(5000)의 약수 — chunk 하나가 두 파일에 걸치지 않는다 */
  public static final int CHUNK_SIZE = 1000;

  private final JobBuilderFactory jobBuilderFactory;
  private final StepBuilderFactory stepBuilderFactory;
  private final TemplateJobListener templateJobListener;
  private final TemplateStepListener templateStepListener;
  private final BatchHistoryDao batchHistoryDao;
  private final TradeDao tradeDao;
  private final TradeFileProperties properties;
  private final TradeFileCodec codec;

  @Bean(JOB_NAME)
  public Job tradeExportJob(@Qualifier(PREPARE_STEP) Step prepareStep,
                            @Qualifier(WRITE_STEP) Step writeStep,
                            @Qualifier(FINISH_STEP) Step finishStep) {
    return jobBuilderFactory.get(JOB_NAME)
            // 등록 순서대로 beforeJob 이 호출되므로 jobId 생성(TemplateJobListener)이 먼저 와야 한다
            .listener(templateJobListener)
            .listener(new BatchHistoryJobListener(batchHistoryDao, new TradeHistorySummarizer(WRITE_STEP)))
            .start(prepareStep)
            .next(writeStep)
            .next(finishStep)
            .build();
  }

  @Bean(PREPARE_STEP)
  public Step tradeExportPrepareStep(@Qualifier("masterTransactionManager") PlatformTransactionManager transactionManager) {
    return stepBuilderFactory.get(PREPARE_STEP)
            .listener(templateStepListener)
            .tasklet(new TradeExportPrepareTasklet(tradeDao, properties))
            .transactionManager(transactionManager)
            .build();
  }

  @Bean(WRITE_STEP)
  public Step tradeExportWriteStep(@Qualifier("tradeExportReader") MyBatisCursorItemReader<Trade> reader,
                                   TradeExportProcessor processor,
                                   @Qualifier("tradeExportWriter") TradeFileItemWriter writer,
                                   @Qualifier("masterTransactionManager") PlatformTransactionManager transactionManager) {
    return stepBuilderFactory.get(WRITE_STEP)
            .listener(templateStepListener)
            .<Trade, TradeDetail>chunk(CHUNK_SIZE)
            .reader(reader)
            .processor(processor)
            .writer(writer)
            .transactionManager(transactionManager)
            .build();
  }

  @Bean(FINISH_STEP)
  public Step tradeExportFinishStep(@Qualifier("masterTransactionManager") PlatformTransactionManager transactionManager) {
    return stepBuilderFactory.get(FINISH_STEP)
            .listener(templateStepListener)
            .tasklet(new TradeExportFinishTasklet(properties, codec))
            .transactionManager(transactionManager)
            .build();
  }

  /** 거래일자 거래를 거래번호 순으로 커서 조회 (재시작 시 읽은 건수만큼 건너뛴다) */
  @Bean
  @StepScope
  public MyBatisCursorItemReader<Trade> tradeExportReader(
          @Value("#{jobParameters['" + TradeExecutionKey.TRADE_DATE + "']}") String tradeDate,
          @Qualifier("masterSqlSessionFactory") SqlSessionFactory sqlSessionFactory) {
    Map<String, Object> parameterValues = new HashMap<>();
    parameterValues.put("tradeDate", LocalDate.parse(tradeDate));

    return new MyBatisCursorItemReaderBuilder<Trade>()
            .sqlSessionFactory(sqlSessionFactory)
            .queryId("com.template.batch.dao.master.TradeDao.findByTradeDate")
            .parameterValues(parameterValues)
            .build();
  }

  @Bean
  @StepScope
  public TradeFileItemWriter tradeExportWriter(
          @Value("#{jobParameters['" + TradeExecutionKey.TRADE_DATE + "']}") String tradeDate,
          @Value("#{jobExecutionContext['" + TradeExecutionKey.TOTAL_FILES + "']}") Integer totalFiles) {
    return new TradeFileItemWriter(properties.getExportDir(), LocalDate.parse(tradeDate), totalFiles, codec);
  }
}
