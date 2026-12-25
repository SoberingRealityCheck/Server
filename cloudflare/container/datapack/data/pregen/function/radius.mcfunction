# /function pregen:radius {r:1000}   the same with your own radius, in blocks
# Commands in a function print nothing, hence the message.
cs world
cs shape square
cs center
$cs radius $(r)
cs start
$tellraw @s "Generating $(r) blocks around you. Progress: /cs progress. Stop: /function pregen:stop. If a run was already going, it carries on instead. 1500 blocks take about 40 minutes and 5000 about 7 hours, and chunks load more slowly for players until it ends."
