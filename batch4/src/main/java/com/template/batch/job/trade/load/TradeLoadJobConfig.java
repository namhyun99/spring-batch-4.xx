package com.template.batch.job.trade.load;

import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.dao.slave.TradeRecvDao;
import com.template.batch.entity.slave.TradeRecv;
import com.template.batch.job.trade.TradeExecutionKey;
import com.template.batch.job.trade.TradeFileProperties;
import com.template.batch.job.trade.TradeHistorySummarizer;
import com.template.batch.job.trade.file.TradeFileCodec;
import com.template.batch.job.trade.file.TradeRecord;
import com.template.batch.listener.TemplateJobListener;
import com.template.batch.listener.TemplateStepListener;
import com.template.batch.listener.history.BatchHistoryJobListener;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.configuration.annotation.JobBuilderFactory;
import org.springframework.batch.core.configuration.annotation.StepBuilderFactory;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.MultiResourceItemReader;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;

/**
 * 거래내역 일마감 파일 적재 Job (File → DB). 파일을 두 번 읽는다: 끝까지 검증한 뒤에만 DB 를 건드린다.
 * - PrepareStep [tasklet]       : inbox → work-dir/{일자}/ 이동(또는 재사용), 파일 목록 저장
 * - ValidateStep [chunk, 쓰기 없음]: 전체 검증, 실패 시 첫 오류의 파일명·줄번호를 남기고 Job 실패
 * - ClearStep [tasklet, slave]  : 그 일자 수신분 삭제 (일자 단위 교체)
 * - LoadStep [chunk, slave]     : 같은 파일을 다시 읽어 upsert, 재시작 시 이어 읽기
 */
@Configuration
@RequiredArgsConstructor
public class TradeLoadJobConfig {

  public static final String JOB_NAME = "tradeLoadJob";
  public static final String PREPARE_STEP = "tradeLoadPrepareStep";
  public static final String VALIDATE_STEP = "tradeLoadValidateStep";
  public static final String CLEAR_STEP = "tradeLoadClearStep";
  public static final String LOAD_STEP = "tradeLoadStep";
  public static final int VALIDATE_CHUNK_SIZE = 10000;
  public static final int LOAD_CHUNK_SIZE = 1000;
  public static final int RETRY_LIMIT = 3;

  private static final String TRADE_DATE = "#{jobParameters['" + TradeExecutionKey.TRADE_DATE + "']}";
  private static final String FILE_LIST = "#{jobExecutionContext['" + TradeExecutionKey.FILE_LIST + "']}";

  private final JobBuilderFactory jobBuilderFactory;
  private final StepBuilderFactory stepBuilderFactory;
  private final TemplateJobListener templateJobListener;
  private final TemplateStepListener templateStepListener;
  private final BatchHistoryDao batchHistoryDao;
  private final TradeRecvDao tradeRecvDao;
  private final TradeFileProperties properties;
  private final TradeFileCodec codec;

  @Bean(JOB_NAME)
  public Job tradeLoadJob(@Qualifier(PREPARE_STEP) Step prepareStep,
                          @Qualifier(VALIDATE_STEP) Step validateStep,
                          @Qualifier(CLEAR_STEP) Step clearStep,
                          @Qualifier(LOAD_STEP) Step loadStep) {
    return jobBuilderFactory.get(JOB_NAME)
            // 등록 순서대로 beforeJob 이 호출되므로 jobId 생성(TemplateJobListener)이 먼저 와야 한다
            .listener(templateJobListener)
            .listener(new BatchHistoryJobListener(batchHistoryDao, new TradeHistorySummarizer(LOAD_STEP)))
            .start(prepareStep)
            .next(validateStep)
            .next(clearStep)
            .next(loadStep)
            .build();
  }

  @Bean(PREPARE_STEP)
  public Step tradeLoadPrepareStep(@Qualifier("slaveTransactionManager") PlatformTransactionManager transactionManager) {
    return stepBuilderFactory.get(PREPARE_STEP)
            .listener(templateStepListener)
            .tasklet(new TradeLoadPrepareTasklet(properties))
            .transactionManager(transactionManager)
            .build();
  }

  @Bean(VALIDATE_STEP)
  public Step tradeLoadValidateStep(@Qualifier("tradeLoadValidatingReader") TradeFileValidatingReader reader,
                                    @Qualifier("slaveTransactionManager") PlatformTransactionManager transactionManager) {
    return stepBuilderFactory.get(VALIDATE_STEP)
            .listener(templateStepListener)
            .<TradeRecord, TradeRecord>chunk(VALIDATE_CHUNK_SIZE)
            .reader(reader)
            .writer(items -> {
              // 검증만 한다 — DB 쓰기 없음
            })
            .transactionManager(transactionManager)
            .build();
  }

  @Bean(CLEAR_STEP)
  public Step tradeLoadClearStep(@Qualifier("slaveTransactionManager") PlatformTransactionManager transactionManager) {
    return stepBuilderFactory.get(CLEAR_STEP)
            .listener(templateStepListener)
            .tasklet(new TradeLoadClearTasklet(tradeRecvDao))
            .transactionManager(transactionManager)
            .build();
  }

  @Bean(LOAD_STEP)
  public Step tradeLoadStep(@Qualifier("tradeLoadReader") MultiResourceItemReader<TradeRecord> reader,
                            @Qualifier("tradeLoadProcessor") TradeLoadProcessor processor,
                            TradeRecvWriter writer,
                            @Qualifier("slaveTransactionManager") PlatformTransactionManager transactionManager) {
    return stepBuilderFactory.get(LOAD_STEP)
            .listener(templateStepListener)
            .listener(new TradeFileListCheckListener(properties))
            .<TradeRecord, TradeRecv>chunk(LOAD_CHUNK_SIZE)
            .reader(reader)
            .processor(processor)
            .writer(writer)
            .faultTolerant()
            // 일시적 DB 오류만 재시도한다 (writer 가 write() 안에서 flush 하므로 재시도 범위 안에서 난다)
            .retry(TransientDataAccessException.class)
            .retryLimit(RETRY_LIMIT)
            .transactionManager(transactionManager)
            .build();
  }

  @Bean
  @StepScope
  public TradeFileValidatingReader tradeLoadValidatingReader(@Value(TRADE_DATE) String tradeDate,
                                                             @Value(FILE_LIST) String fileList,
                                                             @Value("#{stepExecution}") StepExecution stepExecution) {
    LocalDate date = LocalDate.parse(tradeDate);
    Resource[] resources = TradeLoadFiles.resources(TradeLoadFiles.workDir(properties, date), fileList);
    // 검증 상태를 메모리에 들고 있으므로 위치를 저장하지 않는다 — 재시작 시 처음부터 다시 검증
    MultiResourceItemReader<TradeRecord> delegate = multiResourceReader("tradeLoadValidateReader", resources, false);
    return new TradeFileValidatingReader(delegate, codec, date, resources,
            stepExecution.getJobExecution().getExecutionContext());
  }

  @Bean
  @StepScope
  public MultiResourceItemReader<TradeRecord> tradeLoadReader(@Value(TRADE_DATE) String tradeDate,
                                                              @Value(FILE_LIST) String fileList) {
    LocalDate date = LocalDate.parse(tradeDate);
    return multiResourceReader("tradeLoadReader",
            TradeLoadFiles.resources(TradeLoadFiles.workDir(properties, date), fileList), true);
  }

  @Bean
  @StepScope
  public TradeLoadProcessor tradeLoadProcessor(@Value(TRADE_DATE) String tradeDate) {
    return new TradeLoadProcessor(LocalDate.parse(tradeDate));
  }

  /** 파일 묶음(이름 순)을 이어 읽는 reader. 주석 접두어를 비워 '#' 로 시작하는 줄도 건너뛰지 않고 검증한다 */
  private MultiResourceItemReader<TradeRecord> multiResourceReader(String name, Resource[] resources, boolean saveState) {
    FlatFileItemReader<TradeRecord> fileReader = new FlatFileItemReader<>();
    fileReader.setName(name + "File");
    fileReader.setEncoding("UTF-8");
    fileReader.setLineMapper(codec.lineMapper());
    fileReader.setComments(new String[0]);
    fileReader.setStrict(true);
    fileReader.setSaveState(saveState);

    MultiResourceItemReader<TradeRecord> reader = new MultiResourceItemReader<>();
    reader.setName(name);
    reader.setResources(resources);
    reader.setDelegate(fileReader);
    reader.setSaveState(saveState);
    reader.setStrict(true);
    return reader;
  }
}
