execute as @a[tag=!station_sent] at @s run function station_demo:begin
execute as @a[tag=station_sent,tag=!station_landed] at @s if dimension minecraft:the_end run function station_demo:landed
