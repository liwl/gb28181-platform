# 阶段 1: Maven + JDK 17 多模块编译打包
FROM maven:3.9.9-eclipse-temurin-17 AS builder
WORKDIR /build
COPY pom.xml .
COPY gb-common/pom.xml gb-common/
COPY gb-domain/pom.xml gb-domain/
COPY gb-media/pom.xml gb-media/
COPY gb-sip/pom.xml gb-sip/
COPY gb-sdk/pom.xml gb-sdk/
COPY gb-license-tool/pom.xml gb-license-tool/
COPY gb-server/pom.xml gb-server/
COPY gb-common/src gb-common/src
COPY gb-domain/src gb-domain/src
COPY gb-media/src gb-media/src
COPY gb-sip/src gb-sip/src
COPY gb-sdk/src gb-sdk/src
COPY gb-license-tool/src gb-license-tool/src
COPY gb-server/src gb-server/src
RUN mvn clean package -pl gb-server -am -DskipTests

# 阶段 2: 精简 JRE 17 运行时（支持 ARM64 鲲鹏/飞腾 与 x86_64 多架构构建）
FROM eclipse-temurin:17-jre
WORKDIR /app
ENV TZ=Asia/Shanghai
COPY --from=builder /build/gb-server/target/gb-server-1.0.0-SNAPSHOT.jar /app/app.jar
EXPOSE 18080 5060/udp 5060/tcp
ENTRYPOINT ["java", "-XX:+UseG1GC", "-Xms512m", "-Xmx1024m", "-jar", "/app/app.jar"]
