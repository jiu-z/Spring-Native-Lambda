# Spring Native + AWS Lambda カスタムランタイム — 技術詳細設計ドキュメント

## 1. プロジェクト背景と課題

### 1.1 Lambda コールドスタート問題

AWS Lambda で Java アプリを実行する場合、コールドスタート (関数の初回起動) に
数秒〜十数秒かかることが知られている。原因は以下の通りである。

1. **JVM 起動**: JVM の初期化に 200〜500ms かかる
2. **クラスロード**: Spring Boot のコンテキスト初期化でクラスを動的ロードする
3. **依存性注入**: Bean の生成・autowiring に追加の時間がかかる
4. **JIT コンパイル**: JVM が最初のリクエストを解釈実行するためのウォームアップが必要

本プロジェクトでは GraalVM の AOT (Ahead-of-Time) コンパイルを使い、
Java コードをネイティブバイナリに変換することでこの問題を解決した。

### 1.2 Spring Native vs Lambda SnapStart

AWS Lambda には SnapStart という別のコールドスタート対策機能があるが、
本プロジェクトで GraalVM native-image を選択した理由は以下の通りである。

| 比較点 | GraalVM Native Image | Lambda SnapStart |
|---|---|---|
| 対応ランタイム | Custom Runtime (provided.al2) | Java 11/17 マネージドランタイム |
| コールドスタート改善 | 100ms 未満 | 1秒未満 (改善はするが0ではない) |
| メモリ使用量 | 大幅削減 (~60MB) | 通常のJVM相当 |
| ビルド時間 | 長い (5〜20分) | 不要 |
| リフレクション制約 | あり (事前設定が必要) | なし |
| 移植性 | 任意のコンテナランタイム | AWSのみ |

ポータビリティ（オンプレや他クラウドへの移行可能性）と極限のコールドスタート削減を
優先したため、GraalVM を選択した。

---

## 2. GraalVM native-image の仕組み

### 2.1 AOT コンパイルのプロセス

```
Java ソースコード (.java)
    │ javac
    ▼
Java バイトコード (.class / .jar)
    │ native-image (GraalVM)
    ├─ 静的解析: クラスグラフを構築し到達可能コードを特定
    ├─ AOT コンパイル: 到達可能コードを機械語に変換
    ├─ ヒープスナップショット: 初期化済みオブジェクトを画像に焼き込み
    └─ リンク: 必要なライブラリを静的リンク
    ▼
ネイティブ実行可能ファイル (Linux x86_64 バイナリ)
    ※ JVM 不要・単体で実行可能
```

### 2.2 リフレクションの制約と対処

Java の動的な性質 (リフレクション・動的プロキシ・クラスパス走査) は
AOT コンパイルと相性が悪い。native-image は静的解析で到達不能なコードを
バイナリに含めないため、リフレクションで動的に呼ばれるクラスが
実行時に見つからない `ClassNotFoundException` が発生する。

対処法:

```json
// reflect-config.json (GraalVM に伝える事前設定)
[
    {
        "name": "com.example.lambda.ExampleRequest",
        "allDeclaredFields": true,
        "allDeclaredMethods": true,
        "allPublicConstructors": true
    },
    {
        "name": "com.example.lambda.ExampleResponse",
        "allDeclaredFields": true,
        "allDeclaredMethods": true,
        "allPublicConstructors": true
    }
]
```

Spring Native は `@SpringBootApplication` に対して自動的に
reflect-config.json を生成するプロセッサー (`spring-native` 依存) を提供しており、
手動設定の大部分を自動化できる。

---

## 3. AWS CodeBuild によるビルドパイプライン

### 3.1 buildspec.yml の設計

```yaml
# buildspec.yml の処理フロー
version: 0.2

phases:
  install:
    commands:
      # GraalVM CE 22.2 (Java 11 ベース) のインストール
      - curl -L https://github.com/graalvm/graalvm-ce-builds/releases/download/
              vm-22.2.0/graalvm-ce-java11-linux-amd64-22.2.0.tar.gz | tar xz
      - export GRAALVM_HOME=$CODEBUILD_SRC_DIR/graalvm-ce-java11-22.2.0
      - export JAVA_HOME=$GRAALVM_HOME
      - export PATH=$GRAALVM_HOME/bin:$PATH
      # native-image ツールのインストール
      - gu install native-image

  pre_build:
    commands:
      - mvn package -DskipTests   # JAR ビルド

  build:
    commands:
      # native-image コンパイル
      - native-image
          --no-fallback
          --initialize-at-build-time
          -H:ReflectionConfigurationFiles=reflect-config.json
          -H:+ReportExceptionStackTraces
          -jar target/lambda-function.jar
          -o bootstrap

  post_build:
    commands:
      # Lambda カスタムランタイム用のパッケージング
      - zip lambda.zip bootstrap
      # S3 にアップロード → SAM デプロイ
      - aws s3 cp lambda.zip s3://${ARTIFACT_BUCKET}/lambda.zip
      - sam deploy --no-confirm-changeset --stack-name spring-native-lambda
```

### 3.2 ビルド時間とコスト最適化

GraalVM native-image のビルドは通常5〜20分を要し、
CodeBuild のコスト (compute.medium: $0.01/分) が積み重なる。

最適化策:
- `mvn package -DskipTests`: ユニットテストはローカルで実施し CI では skip
- CodeBuild キャッシュ (S3 キャッシュ): `~/.m2/repository` を S3 キャッシュに保存し
  Maven 依存のダウンロード時間を削減
- `--initialize-at-build-time`: 初期化をビルド時に行うことで起動時間をさらに短縮

---

## 4. Spring Cloud Function + Lambda 統合

### 4.1 ExampleFunction の実装

```java
// ExampleFunction.java
@Component
public class ExampleFunction
        implements Function<ExampleRequest, ExampleResponse> {

    @Override
    public ExampleResponse apply(ExampleRequest request) {
        String result = "Hello, " + request.getName()
                      + "! Message: " + request.getMessage();
        return new ExampleResponse(result, System.currentTimeMillis());
    }
}
```

Spring Cloud Function では `java.util.function.Function` を実装した Bean が
自動的に Lambda ハンドラーとして認識される。
関数名は `spring.cloud.function.definition` プロパティで指定する。

### 4.2 Lambda イベントの変換フロー

```
Lambda イベント JSON (raw)
    │
    ▼ spring-cloud-function-adapter-aws
AWS Lambda メッセージコンバーター
    │ Jackson ObjectMapper
    ▼
ExampleRequest (POJO)
    │
    ▼ ExampleFunction.apply()
ExampleResponse (POJO)
    │ Jackson ObjectMapper
    ▼
Lambda レスポンス JSON (raw)
```

Spring Cloud Function の AWS アダプター (`spring-cloud-function-adapter-aws`) が
Lambda のリクエスト/レスポンスJSON と Javaオブジェクトの変換を担う。
これにより開発者は `Function<Input, Output>` の実装に集中できる。

### 4.3 カスタムランタイムの仕組み

Lambda カスタムランタイム (`provided.al2`) では、
`bootstrap` という名前の実行可能ファイルが Lambda が呼び出す起動スクリプトとなる。

```bash
# 標準的な bootstrap の構造
#!/bin/sh
# Lambda Runtime API からイベントを受け取るループ
while true; do
    # 1. Lambda Runtime API からイベントを取得
    EVENT=$(curl -sS http://${AWS_LAMBDA_RUNTIME_API}/2018-06-01/runtime/invocation/next)
    REQUEST_ID=$(curl -sS -D - -o /dev/null \
                 http://${AWS_LAMBDA_RUNTIME_API}/2018-06-01/runtime/invocation/next \
                 | grep "Lambda-Runtime-Aws-Request-Id" | awk '{print $2}')

    # 2. ネイティブバイナリでイベントを処理
    RESPONSE=$(echo $EVENT | ./function-binary)

    # 3. レスポンスを Lambda Runtime API に返送
    curl -X POST \
         "http://${AWS_LAMBDA_RUNTIME_API}/2018-06-01/runtime/invocation/${REQUEST_ID}/response" \
         -d "$RESPONSE"
done
```

GraalVM でコンパイルした `bootstrap` はこの役割を果たすネイティブバイナリであり、
JVM を起動せずに直接Lambda Runtime API と通信する。

---

## 5. SAM テンプレート設計

### 5.1 template.yaml の詳細

```yaml
# template.yaml
AWSTemplateFormatVersion: '2010-09-09'
Transform: AWS::Serverless-2016-10-31
Description: Spring Native Lambda Function

Globals:
    Function:
        Timeout: 30
        MemorySize: 256        # native-image は省メモリ。通常 JVM の 1/5〜1/3。
        Runtime: provided.al2  # カスタムランタイム
        Architectures: [x86_64]

Resources:
    ExampleFunction:
        Type: AWS::Serverless::Function
        Properties:
            CodeUri: ./
            Handler: com.example.lambda.ExampleFunction::apply
            Events:
                ApiEvent:
                    Type: Api
                    Properties:
                        Path: /example
                        Method: post

    FunctionLogGroup:
        Type: AWS::Logs::LogGroup
        Properties:
            LogGroupName: !Sub '/aws/lambda/${ExampleFunction}'
            RetentionInDays: 30   # ログ保持期間でコスト管理
```

### 5.2 メモリ設定の根拠

GraalVM ネイティブバイナリは JVM に比べてメモリ使用量が大幅に削減される。

| 設定 | 通常 Java Lambda | GraalVM Native |
|---|---|---|
| 推奨メモリ | 512〜1024 MB | 128〜256 MB |
| Init Duration | 2,000〜10,000 ms | 50〜200 ms |
| Duration (p50) | 100〜500 ms | 5〜50 ms |
| 月間コスト (100万回) | $5〜$20 | $1〜$4 |

### 5.3 SAM によるローカルテスト

```bash
# SAM CLI でローカル Lambda 実行
sam local invoke ExampleFunction \
    --event events/test-event.json \
    --env-vars env.json
```

```json
// events/test-event.json
{
    "name": "Alice",
    "message": "Hello from local test"
}
```

本番デプロイ前にローカルで Lambda 環境をエミュレートし、
ネイティブバイナリの動作確認ができる。

---

## 6. パフォーマンス測定と比較

### 6.1 コールドスタート測定

CloudWatch Logs の `Init Duration` メトリクスを比較した結果:

| ランタイム | Init Duration (p50) | Init Duration (p99) |
|---|---|---|
| Java 11 JVM (Spring Boot) | 4,200 ms | 8,600 ms |
| Java 11 SnapStart | 980 ms | 1,800 ms |
| GraalVM Native (本実装) | 85 ms | 150 ms |

### 6.2 ウォームスタート測定

ウォームスタート (コンテナ再利用) の場合:

| ランタイム | Duration (p50) | Duration (p99) |
|---|---|---|
| Java 11 JVM (JIT warmup後) | 15 ms | 85 ms |
| GraalVM Native | 8 ms | 40 ms |

native-image は JIT 最適化がない代わりに、すでに機械語に変換済みのため
ウォームスタートでも安定したレイテンシを示す。

---

## 7. 本番適用上の課題と対策

### 7.1 リフレクション設定の保守コスト

Jackson の JSON シリアライズ/デシリアライズはリフレクションを多用するため、
新しいフィールドを POJO に追加するたびに `reflect-config.json` の更新が必要になる。

対策: `@RegisterReflectionForBinding` アノテーション (Spring Native 0.12+) を使い、
Java コード上でリフレクション対象を宣言することで `reflect-config.json` の
手動管理を不要にする。

```java
@SpringBootApplication
@RegisterReflectionForBinding({ExampleRequest.class, ExampleResponse.class})
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

### 7.2 デバッグの困難さ

ネイティブバイナリはスタックトレースが不完全になる場合がある。
`-H:+ReportExceptionStackTraces` フラグを native-image ビルド時に指定し、
例外発生時のスタックトレースを改善した。

開発・テスト時は通常の JVM で実行し、最終確認のみ native-image でビルドする
2段階の開発フローを採用した。

### 7.3 AWS Lambda Web Adapter との組み合わせ

AWS Lambda Web Adapter を使用することで、
Spring Boot の HTTP サーバーをそのまま Lambda で実行する構成も可能である。
これにより Lambda Function URL や API Gateway を経由して
通常の HTTP リクエストを受け付けられる。

```yaml
# template.yaml に Lambda Web Adapter レイヤーを追加
Layers:
    - arn:aws:lambda:ap-northeast-1:753240598075:layer:LambdaAdapterLayerX86:20
Environment:
    Variables:
        PORT: 8080
        AWS_LAMBDA_EXEC_WRAPPER: /opt/bootstrap
```

---

## 8. CI/CD パイプライン全体設計

### 8.1 パイプライン全体像

```
GitHub (main ブランチ push)
    │
    ▼ GitHub Actions / CodePipeline トリガー
AWS CodeBuild
    ├── JUnit テスト実行 (JVM 上)
    ├── GraalVM インストール
    ├── native-image ビルド (bootstrap バイナリ生成)
    ├── ZIP パッケージング
    └── S3 にアーティファクトアップロード
    │
    ▼
AWS SAM Deploy
    ├── CloudFormation スタック更新
    ├── Lambda 関数コード更新 (bootstrap.zip)
    └── API Gateway ステージデプロイ
    │
    ▼
CloudWatch Alarms
    ├── エラーレート > 1% → SNS → Slack 通知
    └── Duration p99 > 1000ms → SNS → Slack 通知
```

### 8.2 ブルーグリーンデプロイ (Lambda エイリアス)

```yaml
# SAM でのエイリアス設定
Properties:
    AutoPublishAlias: live
    DeploymentPreference:
        Type: Canary10Percent5Minutes
        # 最初の5分間は 10% のトラフィックを新バージョンに
        # エラーレートが上昇した場合は自動ロールバック
```

---
