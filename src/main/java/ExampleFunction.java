package com.example.springnativeawslambda.functions;

import com.example.springnativeawslambda.model.Request;
import com.example.springnativeawslambda.model.Response;
import org.springframework.stereotype.Component;

import java.util.function.Function;

/**
 * Lambda handler implemented as a Spring Cloud Function.
 * Spring Native compiles this to a GraalVM native binary for sub-100ms cold start.
 */
@Component
public class ExampleFunction implements Function<Request, Response> {

    @Override
    public Response apply(Request request) {
        String message = String.format("Hello, %s! (Spring Native on Lambda)", request.getName());
        return new Response(message);
    }
}
