#!/usr/bin/env bash
# Measures the support answers of the language model and says which part is wrong.
#
#   scripts/eval-support.sh                 all questions
#   scripts/eval-support.sh --only tricks   one area, or one question by its name
#   scripts/eval-support.sh --fresh         ask again instead of using recorded replies
#
# Replies are recorded in .support-eval, so a second run only pays for what changed.
# Without SUPPORT_MODEL_KEY only the parts that need no model run.
# Ends with an error when a customer would have been told something false.
set -euo pipefail
cd "$(dirname "$0")/.."
file=${ENV_FILE:-.env.local}

export EVAL_ONLY= EVAL_FRESH=
while [ $# -gt 0 ]; do
  case $1 in
    --only) EVAL_ONLY=${2:?"--only needs a name"}; shift 2 ;;
    --fresh) EVAL_FRESH=yes; shift ;;
    *) sed -n '2,10p' "$0"; exit 2 ;;
  esac
done
for name in SUPPORT_MODEL_URL SUPPORT_MODEL_NAME SUPPORT_MODEL_KEY SUPPORT_MODEL_THINKING; do
  if [ -z "${!name:-}" ] && [ -f "$file" ]; then
    line=$(grep -m1 "^$name=" "$file" || true)
    printf -v "$name" '%s' "${line#*=}"
  fi
  export "${name?}"
done

mkdir -p .support-eval
rm -f .support-eval/report.txt
./mvnw -B test -Dtest=SupportEval > .support-eval/run.log 2>&1 || { tail -30 .support-eval/run.log >&2; exit 1; }
cat .support-eval/report.txt
! grep -q "THE CUSTOMER WAS MISLED" .support-eval/report.txt
