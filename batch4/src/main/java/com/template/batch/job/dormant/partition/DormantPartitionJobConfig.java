package com.template.batch.job.dormant.partition;

import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.dao.master.DormantUserDao;
import com.template.batch.dao.slave.DormantRestUserDao;
import com.template.batch.entity.master.UserInfo;
import com.template.batch.entity.slave.RestUserInfo;
import com.template.batch.job.dormant.DormantItemLogListener;
import com.template.batch.job.dormant.DormantRetryListener;
import com.template.batch.job.dormant.DormantSkipListener;
import com.template.batch.job.dormant.DormantUserFlagWriter;
import com.template.batch.job.dormant.DormantUserJobConfig;
import com.template.batch.job.dormant.DormantUserMoveWriter;
import com.template.batch.job.dormant.DormantUserProcessor;
import com.template.batch.job.dormant.InvalidUserDataException;
import com.template.batch.listener.TemplateJobListener;
import com.template.batch.listener.TemplateStepListener;
import com.template.batch.listener.history.BatchHistoryJobListener;
import lombok.RequiredArgsConstructor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.batch.MyBatisCursorItemReader;
import org.mybatis.spring.batch.builder.MyBatisCursorItemReaderBuilder;
import org.springframework.batch.core.ItemProcessListener;
import org.springframework.batch.core.ItemReadListener;
import org.springframework.batch.core.ItemWriteListener;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.SkipListener;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.StepExecutionListener;
import org.springframework.batch.core.configuration.annotation.JobBuilderFactory;
import org.springframework.batch.core.configuration.annotation.JobScope;
import org.springframework.batch.core.configuration.annotation.StepBuilderFactory;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.partition.PartitionHandler;
import org.springframework.batch.core.partition.support.TaskExecutorPartitionHandler;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.FLAG_WORKER_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.JOB_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MAX_GRID_SIZE;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_STEP_NAME;
import static com.template.batch.job.dormant.partition.DormantPartitionKeys.MOVE_WORKER_STEP_NAME;

/**
 * 휴면 회원 처리 파티션 Job (1단계 dormantUserJob 의 병렬 버전).
 * - MoveStep [manager]: master 휴면 대상을 USER_ID 범위로 나눠 워커(slave tx)가 REST_USER_INFO upsert
 * - FlagStep [manager]: slave 의 이번 JobInstance 적재분을 USER_ID 범위로 나눠 워커(master tx)가 REST_FLAG = 'Y'
 * 워커의 processor·writer 와 skip/retry 규칙은 1단계와 같다. 범위 분할 규칙은 UserIdRangePartitioner 참고.
 */
@Configuration
@RequiredArgsConstructor
public class DormantPartitionJobConfig {

  private static final String JOB_INSTANCE_ID = "#{stepExecution.jobExecution.jobInstance.instanceId}";
  private static final String TASK_EXECUTOR = "dormantPartitionTaskExecutor";

  private final JobBuilderFactory jobBuilderFactory;
  private final StepBuilderFactory stepBuilderFactory;

  private final TemplateJobListener templateJobListener;
  private final BatchHistoryDao batchHistoryDao;
  private final TemplateStepListener templateStepListener;
  private final DormantRetryListener dormantRetryListener;
  private final DormantItemLogListener dormantItemLogListener;

  @Bean(JOB_NAME)
  public Job dormantUserPartitionJob(@Qualifier(MOVE_STEP_NAME) Step moveStep,
                                     @Qualifier(FLAG_STEP_NAME) Step flagStep) {
    return jobBuilderFactory.get(JOB_NAME)
            .validator(new DormantPartitionParametersValidator())
            // 등록 순서대로 beforeJob 이 호출되므로 jobId 생성(TemplateJobListener)이 먼저 와야 한다
            .listener(templateJobListener)
            .listener(new BatchHistoryJobListener(batchHistoryDao, new DormantPartitionHistorySummarizer()))
            .start(moveStep)
            .next(flagStep)
            .build();
  }

  /**
   * manager Step 은 싱글톤으로 둔다. JobOperator.stop() 등이 Job 밖에서 Step 이름을 조회하므로
   * Step 을 JobScope 로 만들면 그때 ScopeNotActiveException 이 난다. Job 파라미터 gridSize 는 PartitionHandler 에서만 받는다.
   */
  @Bean(MOVE_STEP_NAME)
  public Step dormantPartitionMoveStep(
          @Qualifier("dormantPartitionMovePartitioner") UserIdRangePartitioner partitioner,
          @Qualifier("dormantPartitionMoveHandler") PartitionHandler partitionHandler
  ) {
    return stepBuilderFactory.get(MOVE_STEP_NAME)
            .listener(templateStepListener)
            .partitioner(MOVE_WORKER_STEP_NAME, partitioner)
            .partitionHandler(partitionHandler)
            .build();
  }

  /** gridSize 는 Job 파라미터라 실행 시점에 정해지므로 워커를 나눠 실행하는 PartitionHandler 를 JobScope 로 만든다 */
  @Bean
  @JobScope
  public TaskExecutorPartitionHandler dormantPartitionMoveHandler(
          @Value("#{jobParameters['gridSize']}") Object gridSize,
          @Qualifier(MOVE_WORKER_STEP_NAME) Step workerStep,
          @Qualifier(TASK_EXECUTOR) TaskExecutor taskExecutor
  ) {
    return partitionHandler(gridSize, workerStep, taskExecutor);
  }

  @Bean(MOVE_WORKER_STEP_NAME)
  public Step dormantPartitionMoveWorkerStep(
          @Qualifier("dormantPartitionUserReader") MyBatisCursorItemReader<UserInfo> reader,
          @Qualifier("dormantUserProcessor") DormantUserProcessor processor,
          DormantUserMoveWriter writer,
          @Qualifier("dormantPartitionSkipListener") DormantSkipListener skipListener,
          @Qualifier("slaveTransactionManager") PlatformTransactionManager slaveTransactionManager
  ) {
    return stepBuilderFactory.get(MOVE_WORKER_STEP_NAME)
            .listener(templateStepListener)
            .listener((StepExecutionListener) skipListener)
            .<UserInfo, RestUserInfo>chunk(DormantUserJobConfig.CHUNK_SIZE)
            .reader(reader)
            .processor(processor)
            .writer(writer)
            .listener((ItemReadListener<UserInfo>) dormantItemLogListener)
            .listener((ItemProcessListener<UserInfo, RestUserInfo>) dormantItemLogListener)
            .listener((ItemWriteListener<RestUserInfo>) dormantItemLogListener)
            .faultTolerant()
            // 1단계와 같은 규칙: 데이터 이상은 건너뛰고, 일시적 DB 오류만 재시도한다
            .skip(InvalidUserDataException.class)
            .skipLimit(DormantUserJobConfig.SKIP_LIMIT)
            .retry(TransientDataAccessException.class)
            .retryLimit(DormantUserJobConfig.RETRY_LIMIT)
            .listener((SkipListener<UserInfo, RestUserInfo>) skipListener)
            .listener(dormantRetryListener)
            .transactionManager(slaveTransactionManager)
            .build();
  }

  @Bean(FLAG_STEP_NAME)
  public Step dormantPartitionFlagStep(
          @Qualifier("dormantPartitionFlagPartitioner") UserIdRangePartitioner partitioner,
          @Qualifier("dormantPartitionFlagHandler") PartitionHandler partitionHandler
  ) {
    return stepBuilderFactory.get(FLAG_STEP_NAME)
            .listener(templateStepListener)
            .partitioner(FLAG_WORKER_STEP_NAME, partitioner)
            .partitionHandler(partitionHandler)
            .build();
  }

  @Bean
  @JobScope
  public TaskExecutorPartitionHandler dormantPartitionFlagHandler(
          @Value("#{jobParameters['gridSize']}") Object gridSize,
          @Qualifier(FLAG_WORKER_STEP_NAME) Step workerStep,
          @Qualifier(TASK_EXECUTOR) TaskExecutor taskExecutor
  ) {
    return partitionHandler(gridSize, workerStep, taskExecutor);
  }

  private static TaskExecutorPartitionHandler partitionHandler(Object gridSize, Step workerStep, TaskExecutor taskExecutor) {
    TaskExecutorPartitionHandler handler = new TaskExecutorPartitionHandler();
    handler.setStep(workerStep);
    handler.setGridSize(DormantPartitionParametersValidator.gridSizeOf(gridSize));
    handler.setTaskExecutor(taskExecutor);
    return handler;
  }

  @Bean(FLAG_WORKER_STEP_NAME)
  public Step dormantPartitionFlagWorkerStep(
          @Qualifier("dormantPartitionFlagReader") MyBatisCursorItemReader<RestUserInfo> reader,
          DormantUserFlagWriter writer,
          @Qualifier("masterTransactionManager") PlatformTransactionManager masterTransactionManager
  ) {
    return stepBuilderFactory.get(FLAG_WORKER_STEP_NAME)
            .listener(templateStepListener)
            .<RestUserInfo, RestUserInfo>chunk(DormantUserJobConfig.CHUNK_SIZE)
            .reader(reader)
            .writer(writer)
            .transactionManager(masterTransactionManager)
            .build();
  }

  /** master 휴면 대상 범위 분할. manager StepExecution 안에서 평가된다 */
  @Bean
  @StepScope
  public UserIdRangePartitioner dormantPartitionMovePartitioner(
          @Value("#{jobParameters['baseDate']}") String baseDate,
          DormantUserDao dormantUserDao
  ) {
    LocalDateTime cutoff = cutoff(baseDate);
    return new UserIdRangePartitioner(
            () -> dormantUserDao.countDormantTargets(cutoff),
            offset -> dormantUserDao.findDormantTargetIdAt(cutoff, offset));
  }

  /** slave 의 이번 JobInstance 적재분 범위 분할 */
  @Bean
  @StepScope
  public UserIdRangePartitioner dormantPartitionFlagPartitioner(
          @Value(JOB_INSTANCE_ID) Long jobInstanceId,
          DormantRestUserDao dormantRestUserDao
  ) {
    return new UserIdRangePartitioner(
            () -> dormantRestUserDao.countByJobInstanceId(jobInstanceId),
            offset -> dormantRestUserDao.findUserIdAtByJobInstanceId(jobInstanceId, offset));
  }

  /** 워커 자기 범위의 휴면 대상. 경계는 Partitioner 가 워커 StepExecutionContext 에 넣어 둔다 */
  @Bean
  @StepScope
  public MyBatisCursorItemReader<UserInfo> dormantPartitionUserReader(
          @Value("#{jobParameters['baseDate']}") String baseDate,
          @Value("#{stepExecutionContext['fromUserId']}") String fromUserId,
          @Value("#{stepExecutionContext['toUserId']}") String toUserId,
          @Qualifier("masterSqlSessionFactory") SqlSessionFactory sqlSessionFactory
  ) {
    Map<String, Object> parameterValues = new HashMap<>();
    parameterValues.put("cutoff", cutoff(baseDate));
    parameterValues.put("fromUserId", fromUserId);
    parameterValues.put("toUserId", toUserId);

    return new MyBatisCursorItemReaderBuilder<UserInfo>()
            .sqlSessionFactory(sqlSessionFactory)
            .queryId("com.template.batch.dao.master.DormantUserDao.findDormantTargetsInRange")
            .parameterValues(parameterValues)
            .build();
  }

  /** 워커 자기 범위의 이번 JobInstance 적재분 */
  @Bean
  @StepScope
  public MyBatisCursorItemReader<RestUserInfo> dormantPartitionFlagReader(
          @Value(JOB_INSTANCE_ID) Long jobInstanceId,
          @Value("#{stepExecutionContext['fromUserId']}") String fromUserId,
          @Value("#{stepExecutionContext['toUserId']}") String toUserId,
          @Qualifier("slaveSqlSessionFactory") SqlSessionFactory sqlSessionFactory
  ) {
    Map<String, Object> parameterValues = new HashMap<>();
    parameterValues.put("jobInstanceId", jobInstanceId);
    parameterValues.put("fromUserId", fromUserId);
    parameterValues.put("toUserId", toUserId);

    return new MyBatisCursorItemReaderBuilder<RestUserInfo>()
            .sqlSessionFactory(sqlSessionFactory)
            .queryId("com.template.batch.dao.slave.DormantRestUserDao.findByJobInstanceIdInRange")
            .parameterValues(parameterValues)
            .build();
  }

  /**
   * DormantSkipListener 는 beforeStep 에서 받은 StepExecution 을 필드에 담는다.
   * 워커 Step 하나를 여러 스레드가 동시에 실행하므로 StepScope 로 워커 StepExecution 마다 새 인스턴스를 쓴다.
   */
  @Bean
  @StepScope
  public DormantSkipListener dormantPartitionSkipListener() {
    return new DormantSkipListener();
  }

  /** 이 Job 전용 스레드 풀. 상한은 gridSize 허용 최대값과 같다 */
  @Bean(TASK_EXECUTOR)
  public TaskExecutor dormantPartitionTaskExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(MAX_GRID_SIZE);
    executor.setMaxPoolSize(MAX_GRID_SIZE);
    executor.setThreadNamePrefix("dormant-partition-");
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.initialize();
    return executor;
  }

  private static LocalDateTime cutoff(String baseDate) {
    return LocalDate.parse(baseDate).minusYears(1).atStartOfDay();
  }
}
