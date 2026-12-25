# The part that changes often, so a redeploy after an edit is quick.
FROM elysium-render-base
COPY runner.py options.txt DistantHorizons.toml /render/
COPY entry.py /job/run_job.py
CMD ["python3", "/job/run_job.py"]
