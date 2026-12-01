# Imagem "runner" do Perseus: ambiente isolado e reproduzível para compilar, testar e
# verificar os projetos gerados. A harness corre no host e usa esta imagem através do Docker CLI.
#
# Base: imagem oficial do Maven 3.9.9 com o JDK 21 (Eclipse Temurin), a mesma versão de Maven
# do Maven Wrapper. O digest fixa a imagem exata: a mesma tag nunca muda de conteúdo para nós.
FROM maven:3.9.9-eclipse-temurin-21@sha256:3a4ab3276a087bf276f79cae96b1af04f53731bec53fb2e651aca79e4b10211e

# A imagem base corre como root. Criamos um utilizador sem privilégios e usamo-lo por omissão.
# (A harness ainda passa --user com o dono da pasta do projeto, para os ficheiros criados em
# target/ pertencerem ao utilizador do host e não ao root.)
RUN groupadd --gid 10001 perseus \
    && useradd --uid 10001 --gid perseus --no-create-home --shell /usr/sbin/nologin perseus

# A imagem base define MAVEN_CONFIG=/root/.m2, uma pasta a que um utilizador normal não acede.
# A cache de dependências é montada em /m2 e indicada ao Maven com -Dmaven.repo.local=/m2.
ENV MAVEN_CONFIG="" \
    HOME=/tmp

# Sem o entrypoint da imagem base (copia ficheiros para /root e não é necessário):
# o comando "mvn ..." é passado explicitamente pela harness.
ENTRYPOINT []

USER perseus
WORKDIR /workspace
