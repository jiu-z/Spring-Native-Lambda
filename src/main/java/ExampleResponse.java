package com.example.lambda;

/**
 * Lambda output payload schema.
 * Serialized to JSON and returned as the Lambda function result.
 */
public class ExampleResponse {

    private String result;
    private long   processedAt;

    public ExampleResponse() {}

    public ExampleResponse(String result, long processedAt) {
        this.result      = result;
        this.processedAt = processedAt;
    }

    public String getResult()              { return result; }
    public void setResult(String r)        { this.result = r; }

    public long getProcessedAt()           { return processedAt; }
    public void setProcessedAt(long ts)    { this.processedAt = ts; }

    @Override
    public String toString() {
        return "ExampleResponse{result='" + result + "', processedAt=" + processedAt + "}";
    }
}
