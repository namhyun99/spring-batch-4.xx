package com.template.batch.job.trade.load;

import com.template.batch.job.trade.TradeFileProperties;
import com.template.batch.job.trade.TradeFiles;
import com.template.batch.job.trade.file.TradeFileLayout;
import com.template.batch.job.trade.file.TradeFileName;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * 적재 작업 폴더 도우미: work-dir/{yyyyMMdd}/ 의 파일 목록과 "이름:크기" 목록 문자열.
 */
final class TradeLoadFiles {

  private TradeLoadFiles() {
  }

  static Path workDir(TradeFileProperties properties, LocalDate tradeDate) {
    return properties.getWorkDir().resolve(tradeDate.format(TradeFileLayout.DATE));
  }

  /** 작업 폴더의 그 일자 정식 파일 (이름 순) */
  static List<Path> list(Path workDir, LocalDate tradeDate) throws IOException {
    return TradeFiles.list(workDir, name -> TradeFileName.matches(name, tradeDate));
  }

  /** "이름:크기,이름:크기" — 준비 Step 이 저장하고 적재 Step 이 다시 만들어 비교한다 */
  static String describe(List<Path> files) {
    StringBuilder sb = new StringBuilder();
    for (Path file : files) {
      if (sb.length() > 0) {
        sb.append(',');
      }
      try {
        sb.append(file.getFileName()).append(':').append(Files.size(file));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return sb.toString();
  }

  /** 저장된 목록 문자열의 파일들을 작업 폴더 리소스로 (목록 순서 = 이름 순) */
  static Resource[] resources(Path workDir, String fileList) {
    String[] entries = fileList.split(",");
    Resource[] resources = new Resource[entries.length];
    for (int i = 0; i < entries.length; i++) {
      String name = entries[i].substring(0, entries[i].lastIndexOf(':'));
      resources[i] = new FileSystemResource(workDir.resolve(name).toFile());
    }
    return resources;
  }
}
