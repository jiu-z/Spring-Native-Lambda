package com.example.lambda;

/**
 * Lambda input payload schema.
 * Deserialized from the raw Lambda event JSON by Spring Cloud Function.
 */
public class ExampleRequest {

    private String name;
    private String message;

    public ExampleRequest() {}

    public ExampleRequest(String name, String message) {
        this.name    = name;
        this.message = message;
    }

    public String getName()              { return name; }
    public void setName(String name)     { this.name = name; }

    public String getMessage()           { return message; }
    public void setMessage(String msg)   { this.message = msg; }

    @Override
    public String toString() {
        return "ExampleRequest{name='" + name + "', message='" + message + "'}";
    }
}
