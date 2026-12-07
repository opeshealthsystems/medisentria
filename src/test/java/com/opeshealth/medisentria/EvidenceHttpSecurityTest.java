package com.opeshealth.medisentria;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class EvidenceHttpSecurityTest {
    private static final String ISSUER="https://synthetic.invalid/medisentria";
    private static final RSAKey KEY=key(), FOREIGN_KEY=key();
    private static final HttpServer JWKS=server();
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    @Value("${local.server.port}") int port;

    private static RSAKey key(){
        try { return new RSAKeyGenerator(2048).keyID("synthetic-test-key").generate(); }
        catch (JOSEException ex) { throw new ExceptionInInitializerError(ex); }
    }
    private static HttpServer server(){
        try {
            HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            byte[] bytes=new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/jwks",ex->{
                try {
                    ex.getResponseHeaders().set("Content-Type","application/json");
                    ex.sendResponseHeaders(200,bytes.length);
                    ex.getResponseBody().write(bytes);
                } finally { ex.close(); }
            });
            server.start();return server;
        } catch(Exception ex){ throw new ExceptionInInitializerError(ex); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry){
        registry.add("app.auth.issuer",()->ISSUER);
        registry.add("app.auth.jwks-uri",()->"http://127.0.0.1:"+JWKS.getAddress().getPort()+"/jwks");
    }
    @AfterAll static void stop(){JWKS.stop(0);}
    private String token(RSAKey signingKey,String issuer,String audience,Object tenant,Object facility,String scope,Instant expiry) throws Exception {
        var builder=new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject("synthetic-actor").issueTime(Date.from(Instant.now().minusSeconds(600))).claim("scope",scope);
        if(tenant!=null) builder.claim("tenant_id",tenant);
        if(facility!=null) builder.claim("facility_id",facility);
        if(expiry!=null) builder.expirationTime(Date.from(expiry));
        var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(),builder.build());
        jwt.sign(new RSASSASigner(signingKey));return jwt.serialize();
    }
    private String valid(UUID tenant,UUID facility,String scope) throws Exception{
        return token(KEY,ISSUER,"medisentria",tenant.toString(),facility.toString(),scope,Instant.now().plusSeconds(300));
    }
    private HttpResponse<String> request(String method,String path,String jwt,String body,UUID spoofTenant,UUID spoofFacility) throws Exception{
        var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(10));
        if(jwt!=null) req.header("Authorization","Bearer "+jwt);
        if(spoofTenant!=null) req.header("X-Tenant-Id",spoofTenant.toString());
        if(spoofFacility!=null) req.header("X-Facility-Id",spoofFacility.toString());
        if(body!=null) req.header("Content-Type","application/json");
        req.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body));
        return HTTP.send(req.build(),HttpResponse.BodyHandlers.ofString());
    }
    private String payload(UUID event,UUID evidence,String classification){
        String value=classification==null?"null":"\""+classification+"\"";
        return """
                {"eventId":"%s","revision":1,"codeSystem":"urn:synthetic:codes","codeVersion":"1","diseaseCode":"A","recordedClassification":%s,"evidenceRef":"%s","retracted":false}
                """.formatted(event,value,evidence);
    }
    @Test void signedClaimsAndScopesAreEnforcedOverHttp() throws Exception {
        UUID tenant=UUID.randomUUID(),facility=UUID.randomUUID(),episode=UUID.randomUUID();
        UUID anotherTenant=UUID.randomUUID(),anotherFacility=UUID.randomUUID();
        String path="/api/v1/episodes/"+episode, post=path+"/evidence";
        String body=payload(UUID.randomUUID(),UUID.randomUUID(),"CONFIRMED");
        String read=valid(tenant,facility,"surveillance:read");
        String write=valid(tenant,facility,"surveillance:write");
        assertEquals(401,request("GET",path,null,null,null,null).statusCode());
        assertEquals(403,request("POST",post,read,body,null,null).statusCode());
        assertEquals(404,request("GET",path,read,null,null,null).statusCode());
        assertEquals(200,request("POST",post,write,body,anotherTenant,anotherFacility).statusCode());
        assertEquals(403,request("GET",path,write,null,null,null).statusCode());
        assertEquals(200,request("GET",path,read,null,null,null).statusCode());
        assertEquals(404,request("GET",path,valid(anotherTenant,facility,"surveillance:read"),null,tenant,facility).statusCode());
        assertEquals(404,request("GET",path,valid(tenant,anotherFacility,"surveillance:read"),null,tenant,facility).statusCode());
        String malformed="/api/v1/episodes/"+UUID.randomUUID();
        assertEquals(400,request("POST",malformed+"/evidence",write,payload(UUID.randomUUID(),UUID.randomUUID(),null),null,null).statusCode());
        assertEquals(404,request("GET",malformed,read,null,null,null).statusCode());
    }
    @Test void invalidTokensNeverReachBusinessEndpoint() throws Exception{
        UUID tenant=UUID.randomUUID(),facility=UUID.randomUUID();
        String path="/api/v1/snapshot",scope="surveillance:read",aud="medisentria";
        Instant future=Instant.now().plusSeconds(300);
        String t=tenant.toString(),f=facility.toString();
        var invalid=List.of(
            token(FOREIGN_KEY,ISSUER,aud,t,f,scope,future),
            token(KEY,"https://wrong.invalid",aud,t,f,scope,future),
            token(KEY,ISSUER,"medifinia",t,f,scope,future),
            token(KEY,ISSUER,aud,t,f,scope,Instant.now().minusSeconds(300)),
            token(KEY,ISSUER,aud,t,f,scope,null),
            token(KEY,ISSUER,aud,t,null,scope,future),
            token(KEY,ISSUER,aud,List.of(t),f,scope,future),
            token(KEY,ISSUER,aud,"1-1-1-1-1",f,scope,future),
            token(KEY,ISSUER,aud,t,new UUID(0,0).toString(),scope,future)
        );
        for(String jwt:invalid) assertEquals(401,request("GET",path,jwt,null,null,null).statusCode());
        assertEquals(200,request("GET",path,valid(tenant,facility,scope),null,null,null).statusCode());
    }
}
