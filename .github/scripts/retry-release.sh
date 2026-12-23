#!/usr/bin/env bash
# Reruns the failed jobs of a release run until it succeeds, as long as they
# failed only because GitHub had no machine for them. Any other failure, and
# a run that was cancelled by hand, is left alone.
#
# usage: retry-release.sh <run id>     needs gh, and GITHUB_REPOSITORY
set -euo pipefail

run=$1
[[ $run =~ ^[0-9]+$ ]] || { echo "::error::Not a run id: $run"; exit 2; }
api=repos/$GITHUB_REPOSITORY/actions/runs/$run
poll_s=${POLL_SECONDS:-30}

# a request that fails now and then must not end the wait
get() {
  local try
  for try in 1 2 3 4 5; do
    gh api "$@" && return
    sleep "$poll_s"
  done
  return 1
}

while true; do
  while state=$(get "$api" --jq '"\(.status) \(.conclusion) \(.run_attempt)"') && [[ $state != completed* ]]; do
    sleep "$poll_s"
  done
  [[ -n $state ]] || { echo "::error::GitHub does not tell the state of run $run"; exit 1; }
  read -r _ conclusion attempt <<< "$state"
  echo "Attempt $attempt: $conclusion"
  [[ $conclusion == success ]] && exit 0

  jobs=$(get --paginate "$api/jobs" --jq '.jobs[] | select(.conclusion != "success" and .conclusion != "skipped") | "\(.check_run_url) \(.name)"')
  [[ -n $jobs ]] || { echo "::notice::No failed job, not retrying"; exit 0; }
  while read -r check name; do
    notes=$(get "$check/annotations" --jq '.[].message')
    if [[ $notes != *"not acquired by Runner"* ]]; then
      echo "::notice::Not retrying: $name did not fail for want of a machine"
      exit 0
    fi
    echo "No machine for $name"
  done <<< "$jobs"

  # this fails when someone has just rerun it by hand, which is as good
  gh run rerun "$run" --failed --repo "$GITHUB_REPOSITORY" || true
  now=$attempt
  for ((i = 0; i < 10; i++)); do
    now=$(get "$api" --jq .run_attempt)
    [[ $now != "$attempt" ]] && break
    sleep "$poll_s"
  done
  [[ $now != "$attempt" ]] || { echo "::error::Run $run cannot be rerun"; exit 1; }
  echo "Started attempt $now"
done
