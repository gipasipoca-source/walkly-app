-- @TITLE@: watchface per Redmi Watch 6 fatta con Walkly (sorgenti/build.py).
-- Il modo di leggere i dati segue le watchface di Hassan Shakil (github.com/hassan-xsf/watchfaces, licenza MIT).
-- Nessun tocco viene intercettato: la pressione lunga arriva sempre all'orologio e si può cambiare watchface.
local lvgl = require("lvgl")
local dataman = require("dataman")
local DIR = SCRIPT_PATH or "/"
local F = lvgl.FLAG
@PLACE@
@DATA@

local V, RAW = {}, {} -- ultimi valori ricevuti, interi e com'erano (x256); nil = non arrivato o non misurato
local floor, max, min = math.floor, math.max, math.min
local function clamp(v, a, b) return max(a, min(b, v)) end
local function pos(k) local v = V[k]; if type(v) == "number" and v > 0 then return v end end
local function hour()
    local h = V.timeHour or 0
    if V.miscIs24H == 0 then h = h % 12 + (V.miscIsAM == 0 and 12 or 0) end
    return h
end
local DAYS = { SUN = 0, MON = 1, TUE = 2, WED = 3, THU = 4, FRI = 5, SAT = 6 }
local function week()
    local s = V.dateWeekStringShortPascalEN
    local d = type(s) == "string" and DAYS[s:sub(1, 3):upper()]
    return d or (V.dateWeek and V.dateWeek % 7)
end
-- durata del sonno in minuti: ore con i decimali, oppure ore intere più i minuti a parte, oppure già minuti
local function slept()
    local h = RAW.healthSleepDuration
    if type(h) ~= "number" or h <= 0 then return nil end
    local m = V.healthSleepDurationMinute
    if h > 24 * 256 then return h // 256 end
    if h % 256 == 0 and m and m > 0 and m < 60 then return h // 256 * 60 + m end
    return (h * 60 + 128) // 256
end
local function clock(h, m) if V[h] and V[m] then return string.format("%02d:%02d", V[h], V[m]) end; return "--:--" end
-- minuti di alba e tramonto; nil se l'orologio non ha il meteo
local function sun()
    local a, b = V.weatherCurrentSunRiseHour, V.weatherCurrentSunSetHour
    if not a or not b then return nil end
    a, b = a * 60 + (V.weatherCurrentSunRiseMinute or 0), b * 60 + (V.weatherCurrentSunSetMinute or 0)
    if b > a then return a, b end
end
local function daytime()
    local a, b = sun()
    local n = hour() * 60 + (V.timeMinute or 0)
    return n >= (a or 420) and n < (b or 1140), n, a or 420, b or 1140
end
local WX = { [0] = "sun", "partly", "cloud", "rain", "storm", "storm", "snow" }
for c = 7, 12 do WX[c] = "rain" end
for c = 13, 17 do WX[c] = "snow" end
WX[18], WX[19], WX[20] = "fog", "rain", "fog"
for c = 21, 25 do WX[c] = "rain" end
for c = 26, 28 do WX[c] = "snow" end
for c = 29, 32 do WX[c] = "fog" end
for c = 53, 58 do WX[c] = "fog" end
WX[49] = "fog"
local sec_at
local function second()
    if sec_at then return ((V.timeSecond or 0) + os.time() - sec_at) % 60 end
    return os.time() % 60
end
local TIME = { "timeHour", "timeMinute", "miscIs24H", "miscIsAM" }
local SUN = { "weatherCurrentSunRiseHour", "weatherCurrentSunRiseMinute", "weatherCurrentSunSetHour", "weatherCurrentSunSetMinute" }
local DATE = { "dateYear", "dateMonth", "dateDay" }
-- giorni dall'ultima luna nuova (ciclo medio, contato dal 6 gennaio 2000)
local function lunar()
    local y, m, d = V.dateYear, V.dateMonth, V.dateDay
    if not y or not m or not d or y < 2000 then return nil end
    local a = (14 - m) // 12
    y, m = y + 4800 - a, m + 12 * a - 3
    return (d + (153 * m + 2) // 5 + 365 * y + y // 4 - y // 100 + y // 400 - 32045 - 2451550) % 29.530588
end
local function join(...) local o = {}; for _, t in ipairs { ... } do for _, k in ipairs(t) do o[#o + 1] = k end end; return o end

local function dots(s) return (s:reverse():gsub("(%d%d%d)", "%1."):reverse():gsub("^(-?)%.", "%1")) end
local FIELDS
FIELDS = {
    time = { TIME, function() return string.format("%02d:%02d", V.timeHour or 0, V.timeMinute or 0) end },
    hh = { TIME, function() return string.format("%02d", V.timeHour or 0) end },
    mm = { TIME, function() return string.format("%02d", V.timeMinute or 0) end },
    ss = { { "timeSecond" }, function() return string.format("%02d", second()) end },
    secs = { { "timeSecond" }, second },
    mins = { TIME, function() return (V.timeMinute or 0) % 60 end },
    hours = { TIME, function() return ((hour() % 12) * 60 + (V.timeMinute or 0)) // 12 end },
    wk = { { "dateWeek", "dateWeekStringShortPascalEN" }, week },
    mon = { { "dateMonth" }, function() return V.dateMonth end },
    dd = { { "dateDay" }, function() return V.dateDay end },
    steps = { { "healthStepCount" }, function() return V.healthStepCount end },
    goal = { { "healthStepTarget" }, function() return pos("healthStepTarget") end },
    steppct = { { "healthStepCount", "healthStepTarget", "healthStepProgress" }, function()
        local t = pos("healthStepTarget")
        if t and V.healthStepCount then return clamp(V.healthStepCount * 100 // t, 0, 100) end
        return V.healthStepProgress
    end },
    hr = { { "healthHeartRate" }, function() return pos("healthHeartRate") end },
    kcal = { { "healthCalorie" }, function() return V.healthCalorie end },
    kcalpct = { { "healthCalorieProgress" }, function() return V.healthCalorieProgress end },
    kcalp = { { "healthCalorieProgress" }, function() local v = V.healthCalorieProgress; return v and clamp(v, 0, 100) end },
    spo2 = { { "healthOxygenSpO2" }, function() return pos("healthOxygenSpO2") end },
    -- i nomi sono quelli dell'elenco di Xiaomi (dataman_dataSrc_list.txt): lo stress è "pressure"
    stress = { { "healthPressureIndex", "healthStress" }, function() return pos("healthPressureIndex") or pos("healthStress") end },
    sleep = { { "healthSleepDuration", "healthSleepDurationMinute" }, function()
        local m = slept()
        return m and string.format("%dh%02d", m // 60, m % 60)
    end },
    km = { { "healthStepKiloMeter" }, function()
        local k = RAW.healthStepKiloMeter
        if type(k) ~= "number" or k <= 0 then return nil end
        k = (k * 10 + 128) // 256
        return string.format("%d,%d", k // 10, k % 10)
    end },
    hrz = { { "healthHeartRate" }, function() local h = pos("healthHeartRate"); return h and clamp((h - 40) * 100 // 140, 1, 100) end },
    moon = { DATE, function() local d = lunar(); return d and floor(d * 30 / 29.530588 + 0.5) % 30 end },
    phase = { DATE, function() local d = lunar(); return d and floor(d * 8 / 29.530588 + 0.5) % 8 end },
    -- quanto manca alla prossima alba o al prossimo tramonto
    tosun = { join(TIME, SUN), function()
        local a, b = sun()
        if not a then return nil end
        local n = hour() * 60 + (V.timeMinute or 0)
        local m = n < a and a - n or n < b and b - n or a + 1440 - n
        return string.format("%dh%02d", m // 60, m % 60)
    end },
    nextsun = { join(TIME, SUN), function() return daytime() and 1 or 0 end },
    active = { { "healthExerciseDuration" }, function() return V.healthExerciseDuration end },
    stand = { { "healthStandCount" }, function() return V.healthStandCount end },
    standpct = { { "healthStandProgress" }, function() return V.healthStandProgress end },
    temp = { { "weatherCurrentTemperature" }, function() return V.weatherCurrentTemperature end },
    hi = { { "weatherTodayTemperatureMax" }, function() return V.weatherTodayTemperatureMax end },
    lo = { { "weatherTodayTemperatureMin" }, function() return V.weatherTodayTemperatureMin end },
    hum = { { "weatherCurrentHumidity" }, function() return V.weatherCurrentHumidity end },
    rise = { SUN, function() return clock(SUN[1], SUN[2]) end },
    set = { SUN, function() return clock(SUN[3], SUN[4]) end },
    wx = { join({ "weatherCurrentWeather" }, TIME, SUN), function()
        local c = V.weatherCurrentWeather
        if not c then return nil end
        local w = WX[c] or "cloud"
        if not daytime() then w = w == "sun" and "moon" or w == "partly" and "pmoon" or w end
        return w
    end },
    bat = { { "systemStatusBattery" }, function() return V.systemStatusBattery end },
    low = { { "systemStatusBattery" }, function() return (V.systemStatusBattery or 100) <= 20 end },
    charging = { { "systemStatusCharge" }, function() return (V.systemStatusCharge or 0) ~= 0 end },
    bt = { { "systemStatusBluetooth" }, function() return (V.systemStatusBluetooth or 0) ~= 0 end },
    dnd = { { "systemStatusDisturb" }, function() return (V.systemStatusDisturb or 0) ~= 0 end },
}

-- oggetti: si cambia solo quello che è diverso
local cache, vis = {}, {}
local function prop(o, k, v)
    local c = cache[o]
    if not c then c = {}; cache[o] = c end
    if c[k] ~= v then c[k] = v; o:set { [k] = v } end
end
local function show(o, on)
    if vis[o] == on then return end
    vis[o] = on
    if on then o:clear_flag(F.HIDDEN) else o:add_flag(F.HIDDEN) end
end
local function inert(o)
    o:clear_flag(F.SCROLLABLE); o:clear_flag(F.CLICKABLE); o:add_flag(F.EVENT_BUBBLE)
    return o
end
local root = inert(lvgl.Object(nil, { x = OX, y = OY, w = SW, h = SH, bg_color = 0, bg_opa = lvgl.OPA(100), border_width = 0, pad_all = 0, radius = 0 }))
local function img(file, x, y)
    local o = inert(root:Image { src = DIR .. file })
    cache[o] = { src = DIR .. file }
    prop(o, "x", x or 0); prop(o, "y", y or 0)
    return o
end
local function put(o, file, x, y)
    prop(o, "src", DIR .. file); prop(o, "x", floor(x)); prop(o, "y", floor(y)); show(o, true)
end

local draw = {}
-- riga di cifre, parole e unità; ogni pezzo è { file, larghezza, margine, altezza }
function draw.r(e)
    local run, w = {}, 0
    if e.need and FIELDS[e.need][2]() == nil then
        for _, o in ipairs(e.objs) do show(o, false) end
        return
    end
    for _, p in ipairs(e.parts) do
        local v, list = nil, {}
        if p.f then v = FIELDS[p.f][2]() end
        if p.s then
            local s = v == nil and "--" or tostring(v)
            if p.sep and v ~= nil then s = dots(s) end
            for i = 1, #s do list[#list + 1] = STYLES[p.s][s:sub(i, i)] end
        elseif p.words then list[1] = v ~= nil and p.words[v] or nil
        else list[1] = p.file end
        if #list > 0 then
            w = w + (p.gap or 0)
            for _, g in ipairs(list) do run[#run + 1] = { g, w }; w = w + g[2] end
        end
    end
    local x = e.a == "c" and e.x - w // 2 or e.a == "r" and e.x - w or e.x
    for i, o in ipairs(e.objs) do
        local r = run[i]
        if r then put(o, r[1][1], x + r[2] - r[1][3], e.y - r[1][4] // 2) else show(o, false) end
    end
end
function draw.b(e, v)
    if not v or v <= 0 then show(e.o, false); return end
    prop(e.o, "w", max(e.h, floor(e.w * clamp(v, 0, 100) / 100 + 0.5))); show(e.o, true)
end
function draw.v(e, v)
    if not v or v <= 0 then show(e.o, false); return end
    local h = max(e.w, floor(e.h * clamp(v, 0, 100) / 100 + 0.5))
    prop(e.o, "y", e.y + e.h - h); prop(e.o, "h", h); show(e.o, true)
end
function draw.p(e, v)
    local i = v and floor(clamp(v, 0, 100) * #e.files / 100 + 0.5) or 0
    if v and v > 0 and i == 0 then i = 1 end
    if i == 0 then show(e.o, false) else put(e.o, e.files[i], e.x, e.y) end
end
function draw.s(e, v) show(e.o, v == true) end
function draw.i(e, v) local f; if v == nil then f = e.miss else f = e.files[v] end; if f then put(e.o, f, e.x, e.y) else show(e.o, false) end end
function draw.h(e, v) local f = e.files[v % #e.files + 1]; put(e.o, f[1], f[2], f[3]) end

@EARLY@
local deps = {}
for _, e in ipairs(LAYOUT) do
    if e.k == "r" then
        e.objs = {}
        for i = 1, e.n do e.objs[i] = img(e.first, 0, 0); show(e.objs[i], false) end
        e.keys = {}
        for _, p in ipairs(e.parts) do if p.f then e.keys = join(e.keys, FIELDS[p.f][1]) end end
    else
        if e.k == "b" or e.k == "v" then
            local s = min(e.w, e.h)
            e.o = inert(root:Object { x = e.x, y = e.y, w = s, h = s, radius = e.r or s // 2, bg_color = e.color, bg_opa = lvgl.OPA(100), border_width = 0, pad_all = 0 })
        else e.o = img(e.first, e.x or 0, e.y or 0) end
        if e.k ~= "h" then show(e.o, false) end
        e.keys = FIELDS[e.f][1]
    end
    e.go = function() if e.k == "r" then draw.r(e) else draw[e.k](e, FIELDS[e.f][2]()) end end
    for _, k in ipairs(e.keys) do deps[k] = deps[k] or {}; deps[k][e] = true end
    pcall(e.go)
end
@CUSTOM@
for key, set in pairs(deps) do
    pcall(dataman.subscribe, key, root, function(_, v)
        -- numeri enormi, o negativi dove non hanno senso, vogliono dire "non misurato"
        if type(v) == "number" and (v >= 0x7FFF0000 or v < 0 and not key:find("Temperature")) then v = nil end
        RAW[key] = v
        V[key] = type(v) == "number" and v // 256 or v
        if key == "timeSecond" then sec_at = os.time() end
        for e in pairs(set) do pcall(e.go) end
    end)
end
-- i secondi vanno avanti anche se l'orologio non li manda uno per uno; fermi a schermo spento
if deps.timeSecond then
    local function tick() for e in pairs(deps.timeSecond) do pcall(e.go) end end
    local timer = lvgl.Timer { period = 500, cb = tick }
    pageOnPause = function() timer:pause() end
    pageOnResume = function() timer:resume(); tick() end
end
