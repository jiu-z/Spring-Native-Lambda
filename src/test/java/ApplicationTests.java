package com.example.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.payment.model.ExampleRequest;
import com.example.payment.model.ExampleResponse;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.function.context.FunctionCatalog;
import org.springframework.cloud.function.context.test.FunctionalSpringBootTest;

/**
 * Spring Cloud Function のコンテキストテスト。
 * @FunctionalSpringBootTest はフル ApplicationContext を起動せず、
 * Function Bean のみを対象として軽量なコンテキストを起動する。
 * GraalVM native-image のテストにも使用できる。
 */
@FunctionalSpringBootTest
class ApplicationTests {

    @Autowired
    private FunctionCatalog catalog;

    @Test
    void exampleFunction_should_return_greeting() {
        // FunctionCatalog から Function Bean をルックアップ
        // spring.cloud.function.definition=exampleFunction と一致させる
        final Function<ExampleRequest, ExampleResponse> function =
            catalog.lookup(Function.class, "exampleFunction");

        final ExampleRequest request = ExampleRequest.builder()
            .name("TestUser")
            .build();

        final ExampleResponse actual = function.apply(request);

        // レスポンスの saved フラグが true であることを確認
        assertThat(actual.isSaved()).isTrue();
        // レスポンスの name がリクエストの name と一致することを確認
        assertThat(actual.getName()).isEqualTo("TestUser");
    }
}
