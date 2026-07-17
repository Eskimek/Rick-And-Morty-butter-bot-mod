-- ===== TEST PROGRAM FOR BUTTER BOT =====
-- Paste this into the "Program" tab of the Bot Base and press "Save & Run".
--
-- Available API (works like CC: Tweaked):
--   bot.say(text)              speech bubble above the bot
--   bot.pos()                  returns x, y, z of the bot
--   bot.goTo(x, y, z)          walks to a point, returns true or false
--   bot.dig(x, y, z)           breaks a block within roughly 6 blocks
--   bot.scan("name", radius)   finds a block, e.g. "diamond_ore", radius up to 24
--   bot.deliver()              walks to the owner and hands over the backpack
--   bot.inventoryCount()       how many items it carries
--   bot.sleep(seconds)         waits
--   print(...)                 same as bot.say

bot.say("Program start!")
bot.sleep(1)

local x, y, z = bot.pos()
bot.say("I am at " .. x .. ", " .. y .. ", " .. z)

-- look for diamond ore within 16 blocks
local ox, oy, oz = bot.scan("diamond_ore", 16)

if ox then
    bot.say("I see diamond ore at " .. ox .. ", " .. oy .. ", " .. oz .. "!")

    if bot.goTo(ox, oy, oz) then
        bot.dig(ox, oy, oz)
        bot.say("Mined it! Bringing it to you.")
        bot.deliver()
    else
        bot.say("I cannot reach it :(")
    end
else
    bot.say("No diamonds nearby. Digging down instead.")

    for i = 1, 3 do
        local bx, by, bz = bot.pos()
        bot.dig(bx, by - 1, bz)
        bot.sleep(0.5)
    end
end

bot.say("Program finished!")
