const appUpdate = require("../models/appUpdate");

exports.update = async (req, res, next) => {
    try {
        console.log("updation call");
        const { versionCode, versionName } = req.body;
        if (versionCode === undefined || !versionName) {
            return res.status(400).json({
                success: false,
                message: "Version code and version name are required"
            });
        }
        const installedVersionCode = Number(versionCode);
        if (!Number.isInteger(installedVersionCode) || installedVersionCode < 1) {
            return res.status(400).json({
                success: false,
                message: "Invalid version code"
            });
        }
        const latestRelease = await appUpdate.findOne().sort({ versionCode: -1 });
        if (!latestRelease) {
            console.log("no updates");
            return res.status(404).json({
                success: false,
                message: "No published release found"
            });
        }
        const updateAvailable =latestRelease.versionCode > installedVersionCode;
        if (!updateAvailable) {
            console.log("no updates");
            return res.status(200).json({
                success: true,
                updateAvailable: false,
                message: "Application is up to date"
            });
        }
        console.log("update found");
        return res.status(200).json({
            success: true,
            updateAvailable: true,
            versionCode: latestRelease.versionCode,
            versionName: latestRelease.versionName,
            apkUrl: latestRelease.apkUrl,
            apkSize: latestRelease.apkSize,
            sha256: latestRelease.sha256,
            releaseNotes: latestRelease.releaseNotes,
            isMandatory: latestRelease.isMandatory
        });
    } catch (error) {
        next(error);
    }
};