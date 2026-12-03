#!/usr/bin/env bash
# Cria a distribuição do Perseus em target/dist/perseus-<versão>.zip (e o respetivo SHA-256).
# Usado pelo workflow de Release; também pode ser corrido localmente depois de ./mvnw package.
#
# Conteúdo: o lançador, o jar e as bibliotecas (target/), e as pastas que o Perseus usa em tempo de
# execução: template/, docker/ e prompts/. Estas são tiradas do Git (git archive), para a
# distribuição nunca incluir ficheiros locais como .env, target/ do template ou workspace/.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="${ROOT}/target/perseus.jar"
if [ ! -f "${JAR}" ] || [ ! -d "${ROOT}/target/lib" ]; then
  echo "Falta o build. Corre primeiro: ./mvnw package" >&2
  exit 1
fi

VERSION="$(java -jar "${JAR}" --version | awk '{print $2}')"
NAME="perseus-${VERSION}"
OUT="${ROOT}/target/dist"
rm -rf "${OUT}"
mkdir -p "${OUT}/${NAME}/target"

git -C "${ROOT}" archive HEAD perseus template docker prompts docs README.md .env.example \
  | tar -x -C "${OUT}/${NAME}"
cp "${JAR}" "${OUT}/${NAME}/target/"
cp -r "${ROOT}/target/lib" "${OUT}/${NAME}/target/"

(cd "${OUT}" && zip -q -r "${NAME}.zip" "${NAME}" && sha256sum "${NAME}.zip" > "${NAME}.zip.sha256")
echo "${OUT}/${NAME}.zip"
