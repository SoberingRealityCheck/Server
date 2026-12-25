# Server image for the benchmark. Build context: container/, after assemble.py.
FROM eclipse-temurin:25-jre-noble AS java

FROM python:3.13-slim-trixie
COPY --from=java /opt/java/openjdk /opt/java
ENV PATH="/opt/java/bin:${PATH}"
COPY build/server /server
COPY run_job.py bench.py /job/
WORKDIR /server
CMD ["python3", "/job/run_job.py"]
