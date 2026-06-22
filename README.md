# Spring Native + AWS Lambda — GraalVM AOT Cold-Start POC

## Project Overview / プロジェクト概要 / 项目简介

**English**  
A POC demonstrating how to compile Spring Cloud Function with GraalVM native-image and run it as an AWS Lambda custom runtime (bootstrap), dramatically reducing cold-start latency.  
Includes a CI/CD pipeline with AWS CodeBuild and SAM deployment.

**日本語**  
Spring Cloud Function を GraalVM native-image でコンパイルし、AWS Lambda カスタムランタイム（bootstrap）として実行することでコールドスタートを大幅削減する POC。  
AWS CodeBuild + SAM による CI/CD パイプラインを構築。

**中文**  
将 Spring Cloud Function 使用 GraalVM native-image 编译，并作为 AWS Lambda 自定义运行时（bootstrap）运行，大幅降低冷启动延迟的 POC 项目。  
包含基于 AWS CodeBuild + SAM 的 CI/CD 流水线。

## Tech Stack / 技術スタック / 技术栈

- **Language / 言語 / 语言**: Java 11 (GraalVM CE 22.2)
- **Framework / フレームワーク / 框架**: Spring Boot 2.7 + Spring Cloud Function 3.x
- **AOT Compilation / AOTコンパイル / AOT编译**: GraalVM native-image
- **Runtime / 実行基盤 / 运行环境**: AWS Lambda (custom runtime)
- **CI/CD**: AWS CodeBuild (buildspec.yml)
- **Deploy / デプロイ / 部署**: AWS SAM (template.yaml)

## Responsibilities / 担当内容 / 负责内容

- Lambda handler implementation using Spring Cloud Function
- GraalVM native-image build environment setup (CodeBuild)
- Lambda custom runtime (bootstrap) packaging
- SAM template definition

## Key Technical Points / 核心技術ポイント / 核心技术要点

The JVM cold-start problem is solved by compiling to a native binary via GraalVM AOT compilation.  
Compared to Lambda SnapStart: better portability, trade-off of longer build time and reflection constraints.

JVM 起動によるコールドスタート問題を、GraalVM AOT コンパイルによりネイティブバイナリ化することで解決。  
Lambda SnapStart との比較：ポータビリティのメリット、ビルド時間・リフレクション制約のトレードオフ。

通过 GraalVM AOT 编译将应用编译为原生二进制文件，解决 JVM 冷启动问题。  
与 Lambda SnapStart 对比：可移植性更好，代价是构建时间较长且存在反射约束。

## Source Files / 保留コードファイル一覧 / 源码文件

| File | Description |
|---|---|
| `buildspec.yml` | CodeBuild definition (GraalVM native-image build) |
| `src/main/java/ExampleFunction.java` | Spring Cloud Function Lambda handler |
| `template.yaml` | SAM deployment template |
| `Dockerfile` | Native image container build |
| `bootstrap` | Lambda custom runtime entry point |
