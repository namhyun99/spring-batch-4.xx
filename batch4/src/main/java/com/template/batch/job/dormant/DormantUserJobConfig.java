package com.template.batch.job.dormant;

import com.template.batch.dao.master.BatchHistoryDao;
import com.template.batch.entity.master.UserInfo;
import com.template.batch.listener.history.BatchHistoryJobListener;
import com.template.batch.entity.slave.RestUserInfo;
import com.template.batch.listener.TemplateJobListener;
import com.template.batch.listener.TemplateStepListener;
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
import org.springframework.batch.core.configuration.annotation.StepBuilderFactory;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * 휴면 회원 처리 Job.
 * DB 가 다르면 Step 을 나눈다: Step 마다 트랜잭션 매니저가 하나라 한쪽 DB 만 커밋되는 상황이 생기지 않는다.
 * - MoveStep [slave tx] : master 휴면 대상 → slave REST_USER_INFO upsert (+JobInstance ID)
 * - FlagStep [master tx]: slave 의 이번 JobInstance 적재분 → master REST_FLAG = 'Y'
 * 두 Step 은 JobInstance ID 로 연결되므로 재시작해도 이전 적재분을 이어서 처리한다.
 */
@Configuration
@RequiredArgsConstructor
public class DormantUserJobConfig {

  public static final String JOB_NAME = "dormantUserJob";
  public static final String MOVE_STEP_NAME = "dormantUserMoveStep";
  public static final String FLAG_STEP_NAME = "dormantUserFlagStep";
  public static final int CHUNK_SIZE = 5;
  public static final int SKIP_LIMIT = 100;
  public static final int RETRY_LIMIT = 3;

  private static final String JOB_INSTANCE_ID = "#{stepExecution.jobExecution.jobInstance.instanceId}";

  private final JobBuilderFactory jobBuilderFactory;
  private final StepBuilderFactory stepBuilderFactory;

  private final TemplateJobListener templateJobListener;
  private final BatchHistoryDao batchHistoryDao;
  private final TemplateStepListener templateStepListener;
  private final DormantRetryListener dormantRetryListener;
  private final DormantItemLogListener dormantItemLogListener;

  @Bean(JOB_NAME)
  public Job dormantUserJob(@Qualifier(MOVE_STEP_NAME) Step moveStep,
                            @Qualifier(FLAG_STEP_NAME) Step flagStep) {
    return jobBuilderFactory.get(JOB_NAME)
            // 등록 순서대로 beforeJob 이 호출되므로 jobId 생성(TemplateJobListener)이 먼저 와야 한다
            .listener(templateJobListener)
            .listener(new BatchHistoryJobListener(batchHistoryDao, new DormantHistorySummarizer()))
            .start(moveStep)
            .next(flagStep)
            .build();
  }

  @Bean(MOVE_STEP_NAME)
  public Step dormantUserMoveStep(
          @Qualifier("dormantUserReader") MyBatisCursorItemReader<UserInfo> reader,
          @Qualifier("dormantUserProcessor") DormantUserProcessor processor,
          DormantUserMoveWriter writer,
          @Qualifier("slaveTransactionManager") PlatformTransactionManager slaveTransactionManager
  ) {
    DormantSkipListener skipListener = new DormantSkipListener();

    return stepBuilderFactory.get(MOVE_STEP_NAME)
            .listener(templateStepListener)
            .listener((StepExecutionListener) skipListener)
            .<UserInfo, RestUserInfo>chunk(CHUNK_SIZE)
            .reader(reader)
            .processor(processor)
            .writer(writer)
            .listener((ItemReadListener<UserInfo>) dormantItemLogListener)
            .listener((ItemProcessListener<UserInfo, RestUserInfo>) dormantItemLogListener)
            .listener((ItemWriteListener<RestUserInfo>) dormantItemLogListener)
            .faultTolerant()
            // 데이터 이상은 건너뛰고, 일시적 DB 오류만 재시도한다
            .skip(InvalidUserDataException.class)
            .skipLimit(SKIP_LIMIT)
            .retry(TransientDataAccessException.class)
            .retryLimit(RETRY_LIMIT)
            .listener((SkipListener<UserInfo, RestUserInfo>) skipListener)
            .listener(dormantRetryListener)
            .transactionManager(slaveTransactionManager)
            .build();
  }

  @Bean(FLAG_STEP_NAME)
  public Step dormantUserFlagStep(
          @Qualifier("dormantFlagReader") MyBatisCursorItemReader<RestUserInfo> reader,
          DormantUserFlagWriter writer,
          @Qualifier("masterTransactionManager") PlatformTransactionManager masterTransactionManager
  ) {
    return stepBuilderFactory.get(FLAG_STEP_NAME)
            .listener(templateStepListener)
            .<RestUserInfo, RestUserInfo>chunk(CHUNK_SIZE)
            .reader(reader)
            .writer(writer)
            .transactionManager(masterTransactionManager)
            .build();
  }

  /** 휴면 대상 조회. 커서로 읽어 갱신 중에도 페이지 밀림 누락이 없다. */
  @Bean
  @StepScope
  public MyBatisCursorItemReader<UserInfo> dormantUserReader(
          @Value("#{jobParameters[baseDate]}") String baseDate,
          @Qualifier("masterSqlSessionFactory") SqlSessionFactory sqlSessionFactory
  ) {
    Map<String, Object> parameterValues = new HashMap<>();
    parameterValues.put("cutoff", LocalDate.parse(baseDate).minusYears(1).atStartOfDay());

    return new MyBatisCursorItemReaderBuilder<UserInfo>()
            .sqlSessionFactory(sqlSessionFactory)
            .queryId("com.template.batch.dao.master.DormantUserDao.findDormantTargets")
            .parameterValues(parameterValues)
            .build();
  }

  @Bean
  @StepScope
  public DormantUserProcessor dormantUserProcessor(@Value(JOB_INSTANCE_ID) Long jobInstanceId) {
    return new DormantUserProcessor(jobInstanceId);
  }

  /** 이번 JobInstance 가 slave 에 적재한 회원 조회. */
  @Bean
  @StepScope
  public MyBatisCursorItemReader<RestUserInfo> dormantFlagReader(
          @Value(JOB_INSTANCE_ID) Long jobInstanceId,
          @Qualifier("slaveSqlSessionFactory") SqlSessionFactory sqlSessionFactory
  ) {
    Map<String, Object> parameterValues = new HashMap<>();
    parameterValues.put("jobInstanceId", jobInstanceId);

    return new MyBatisCursorItemReaderBuilder<RestUserInfo>()
            .sqlSessionFactory(sqlSessionFactory)
            .queryId("com.template.batch.dao.slave.DormantRestUserDao.findByJobInstanceId")
            .parameterValues(parameterValues)
            .build();
  }
}
