FROM azul/zulu-openjdk:25.0.4.1-jre@sha256:5eb40657499b190e3a574c42a82b801e05720288c59034b938f837b5c07f45f2

# BEGIN shared container security updates
RUN . /etc/os-release && test "$ID" = "ubuntu" && test "$VERSION_ID" = "22.04" \
    && apt-get update \
    && printf '%s\n' apt=2.4.15ubuntu0.1 libapt-pkg6.0=2.4.15ubuntu0.1 libbrotli1=1.0.9-2ubuntu0.1 libc-bin=2.35-0ubuntu3.20 libc6=2.35-0ubuntu3.20 locales=2.35-0ubuntu3.20 > /tmp/osdu-apt-approved \
    && apt-get -s install -y --no-install-recommends --only-upgrade --no-remove apt=2.4.15ubuntu0.1 libapt-pkg6.0=2.4.15ubuntu0.1 libbrotli1=1.0.9-2ubuntu0.1 libc-bin=2.35-0ubuntu3.20 libc6=2.35-0ubuntu3.20 locales=2.35-0ubuntu3.20 > /tmp/osdu-apt-plan \
    && awk 'NR==FNR {split($0,p,"="); approved[p[1]]=p[2]; next} $1=="Inst" {split(substr($0,index($0,"(")+1),v," " ); if (!($2 in approved) || approved[$2]!=v[1]) exit 1}' /tmp/osdu-apt-approved /tmp/osdu-apt-plan \
    && apt-get install -y --no-install-recommends --only-upgrade --no-remove apt=2.4.15ubuntu0.1 libapt-pkg6.0=2.4.15ubuntu0.1 libbrotli1=1.0.9-2ubuntu0.1 libc-bin=2.35-0ubuntu3.20 libc6=2.35-0ubuntu3.20 locales=2.35-0ubuntu3.20 \
    && rm -rf /var/lib/apt/lists/* /tmp/osdu-apt-approved /tmp/osdu-apt-plan
# END shared container security updates


WORKDIR /app

ARG PROVIDER_NAME
ENV PROVIDER_NAME core-plus
ENV JAVA_TOOL_OPTIONS=""

ARG PORT
ENV PORT $PORT

# Copy plugins
COPY tmp/os-oqm-rabbitmq-*.jar plugins/oqm-rabbitmq.jar
COPY tmp/apd-openid-*.jar plugins/apd-openid.jar
COPY otel/opentelemetry-javaagent.jar /app/telemetry/opentelemetry-javaagent.jar

# Copy the jar to the production image from the builder stage.
COPY indexer-${PROVIDER_NAME}/target/indexer-${PROVIDER_NAME}-*-spring-boot.jar indexer-${PROVIDER_NAME}.jar

# Add a non-root user
RUN groupadd -g 10001 -r nonroot \
  && useradd -g 10001 -r -u 10001 nonroot

# Run as non-root user
USER 10001:10001

# Run the web service on container startup.
#--add-opens args used to open modules and allow illegal(reflection\private classes and fields) access from the code.
CMD java  $JAVA_TOOL_OPTIONS \
          --add-opens java.base/java.lang=ALL-UNNAMED \
          --add-opens java.base/java.lang.reflect=ALL-UNNAMED \
          -Djava.security.egd=indexer:/dev/./urandom \
          -Dloader.path=plugins/ \
          -Dserver.port=${PORT} \
          -Dlog4j.formatMsgNoLookups=true \
          -Dloader.main=org.opengroup.osdu.indexer.IndexerCorePlusApplication \
          -jar /app/indexer-${PROVIDER_NAME}.jar
