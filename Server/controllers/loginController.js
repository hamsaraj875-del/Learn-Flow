// external modules

const { check, validationResult } = require("express-validator");
const dotenv = require("dotenv");
const crypto = require("crypto");
const bcrypt = require("bcrypt");
const emailjs = require("@emailjs/nodejs");

// internal modules

const users = require("../models/users");
const OTP_DURATION = 5 * 60 * 1000;

// Checking user login


exports.loggedIn = (req, res) => {
    if (req.session.isLoggedIn && req.session.userId) {
        return res.status(200).json({
            success: true,
            userId: req.session.userId,
            name: req.session.userName,
            email: req.session.userEmail
        });
    }
    return res.status(401).json({
        success: false,
        userId: "",
        name: "",
        email: ""
    });
};


// user sign up

exports.signUp = [
    check("name")
        .notEmpty()
        .withMessage("Name field cannot be empty")
        .matches(/^[a-zA-Z\s]+$/)
        .withMessage("Name cannot contain special characters"),
    check("email")
        .notEmpty()
        .withMessage("email field cannot be empty")
        .isEmail()
        .withMessage("Enter a valid email id"),
    check("password")
        .isLength({ min: 8 })
        .withMessage("Password should have at least 8 characters")
        .matches(/[a-z]/)
        .withMessage("password should have lower case")
        .matches(/[A-Z]/)
        .withMessage("password should have upper case")
        .matches(/[0-9]/)
        .withMessage("password should have digits")
        .matches(/[^a-zA-Z0-9]/)
        .withMessage("password should have special characters"),
    async (req, res, next) => {
        const errors = validationResult(req);
        const formattedError = {
            name: null,
            email: null,
            password: null,
        };
        if (!errors.isEmpty()) {
            errors.array().forEach((err) => {
                if (!formattedError[err.path]) {
                    formattedError[err.path] = err.msg;
                }
            });
            return res.status(400).json({
                success: false,
                message: formattedError,
                validationError: true,
            });
        }
        try {
            const { name, email, password } = req.body;
            const user = await users.findOne({ email: email });
            if (user) {
                return res.status(409).json({
                    success: false,
                    validationError: false,
                    message: "user already exists",
                });
            }
            req.session.userDetails = { name, email, password };
            const otp = otpGenerator();
            req.session.otp = otp;
            req.session.otpCreatedAt = Date.now();
            req.session.save();
            await generateEmail({ otp, email });
            return res.status(201).json({
                success: true,
                message: "Otp is sent to the email please check the mail",
            });
        } catch (err) {
            console.log(err);
            return res.status(500).json({
                success: false,
                validationError: false,
                message: "Error occurred while sending the email please try again",
            });
        }
    },
];

// OTP generator

const otpGenerator = () => {
    return crypto.randomInt(100000, 1000000);
};

// OTP checker

exports.otp = async (req, res, next) => {
    const { otp } = req.body;
    if (
        !req.session.otp ||
        !req.session.userDetails ||
        !req.session.otpCreatedAt
    ) {
        return res.status(400).json({
            success: false,
            userId: "",
            name: "",
            email:"",
            mes: "OTP session expired. Please request a new OTP."
        });
    }
    const elapsedTime = Date.now() - req.session.otpCreatedAt;
    if (elapsedTime >= OTP_DURATION) {
        delete req.session.otp;
        delete req.session.otpCreatedAt;
        req.session.save();
        return res.status(400).json({
            success: false,
            userId: "",
            name: "",
            email:"",
            mes: "OTP expired. Please request a new OTP."
        });
    }

    if (!otp || String(otp) !== String(req.session.otp)) {
        return res.status(400).json({
            success: false,
            userId: "",
            name: "",
            email:"",
            mes: "Invalid OTP."
        });
    }

    const { name, email, password: passCode } = req.session.userDetails;
    try {
        const password = await bcrypt.hash(passCode, 10);
        const details = new users({
            name,
            email,
            password
        });
        const user = await details.save();
        req.session.userId = user._id;
        req.session.userName = name;
        req.session.userEmail = user.email;
        req.session.isLoggedIn = true;
        delete req.session.otp;
        delete req.session.otpCreatedAt;
        delete req.session.userDetails;
        req.session.save();
        return res.status(200).json({
            success: true,
            userId: user._id,
            name: name,
            email:email,
            mes: "Account created successfully."
        });
    } catch (err) {
        console.log(err);
        return res.status(500).json({
            success: false,
            userId: "",
            name: "",
            email:"",
            mes: "User creation failed. Please try again."
        });
    }
};

// Resend OTP

exports.resendOtp = async (req, res, next) => {
    try {
        if (!req.session.userDetails || !req.session.otpCreatedAt) {
            return res.status(400).json({
                success: false,
                mes: "Signup session expired. Please sign up again."
            });
        }
        const elapsedTime = Date.now() - req.session.otpCreatedAt;
        if (elapsedTime < OTP_DURATION) {
            const remainingTime = OTP_DURATION - elapsedTime;
            return res.status(429).json({
                success: false,
                mes: "Please wait before requesting another OTP.",
                remainingTime
            });
        }
        const { email } = req.session.userDetails;
        const otp = otpGenerator();
        req.session.otp = otp;
        req.session.otpCreatedAt = Date.now();
        req.session.save();
        await generateEmail({ otp, email });
        return res.status(200).json({
            success: true,
            mes: "New OTP sent successfully."
        });
    } catch (err) {
        console.log(err);
        return res.status(500).json({
            success: false,
            mes: "Error occurred while resending OTP."
        });
    }
};

// Email sender

const generateEmail = async ({ otp, email }) => {
    try {
        const templateParams = {
            email: email,
            passcode: otp,
            time: new Date(Date.now() + OTP_DURATION).toLocaleTimeString(),
        };
        const response = await emailjs.send(
            process.env.EMAIL_SERVICE_ID,
            process.env.EMAIL_TEMPLATE_ID,
            templateParams,
            {
                publicKey: process.env.EMAIL_PUBLIC_KEY,
                privateKey: process.env.EMAIL_PRIVATE_KEY,
            }
        );

        return response;

    } catch (err) {
        console.error("EmailJS error:", err);
        throw err;
    }
};

// User login


exports.login = async (req, res, next) => {
    console.log("====LOGIN====");
    const { email, password } = req.body;
    try {
        if (!email || !password) {
            return res.status(400).json({
                success: false,
                message: "Email and password are required"
            });
        }
        const user = await users.findOne({ email: email });
        if (!user || !(await bcrypt.compare(password, user.password))) {
            delete req.session.userId;
            delete req.session.userName;
            delete req.session.userEmail;
            delete req.session.isLoggedIn;
            return req.session.save((err) => {
                if (err) {
                    return res.status(500).json({
                        success: false,
                        message: "Session error"
                    });
                }
                return res.status(401).json({
                    success: false,
                    message: "Invalid email or password"
                });
            });
        }
        req.session.regenerate((err) => {
            if (err) {
                return res.status(500).json({
                    success: false,
                    message: "Session error"
                });
            }
            req.session.isLoggedIn = true;
            req.session.userName = user.name;
            req.session.userEmail = user.email;
            req.session.userId = user._id;
            req.session.save((err) => {
                if (err) {
                    return res.status(500).json({
                        success: false,
                        message: "Session save failed"
                    });
                }
                return res.status(200).json({
                    success: true,
                    userId: user._id,
                    name: user.name,
                    email: user.email
                });
            });
        });
    } catch (err) {
        console.error("Login error:", err);
        return res.status(500).json({
            success: false,
            message: "Internal server error"
        });
    }
};


exports.changeName = async (req, res, next) => {
    console.log("=== name change ===");
    const data = req.body;
    try {
        if (!req.session.isLoggedIn || !req.session.userId) {
            return res.status(401).json({
                success: false,
                mes: "Please login first"
            });
        }
        if (data.userId !== req.session.userId) {
            return res.status(403).json({
                success: false,
                mes: "Unauthorised user access"
            });
        }
        const response = await users.findOneAndUpdate({ _id: req.session.userId }, { $set: { name: data.change } },{ returnDocument: "after" } );
        if (response) {
            console.log("Name successfully updated");
            req.session.userName = data.change;
            return res.status(200).json({
                success: true,
                mes: "Updated successfully"
            });
        }
        console.log("User not found");
        return res.status(404).json({
            success: false,
            mes: "No user found"
        });
    } catch (err) {
        console.log(err);
        return res.status(500).json({
            success: false,
            mes: "Internal server error"
        });
    }
};


exports.changePassword = async (req, res, next) => {
    console.log("=== password change ===");
    try {
        const { change:newPassword } = req.body;
        if (!req.session.isLoggedIn || !req.session.userId) {
            return res.status(401).json({
                success: false,
                message: "Please login first"
            });
        }
        if (!newPassword || newPassword.length < 8) {
            return res.status(400).json({
                success: false,
                message: "Password must contain at least 8 characters"
            });
        }

        if (!/[A-Z]/.test(newPassword) ||
            !/[a-z]/.test(newPassword) ||
            !/[0-9]/.test(newPassword) ||
            !/[^A-Za-z0-9]/.test(newPassword)) {
            return res.status(400).json({
                success: false,
                message: "Password must contain uppercase, lowercase, number and special character"
            });
        }
        const user = await users.findById(req.session.userId);
        if (!user) {
            return res.status(404).json({
                success: false,
                message: "User not found"
            });
        }
        const hashedPassword = await bcrypt.hash(newPassword, 12);
        user.password = hashedPassword;
        await user.save();

        return res.status(200).json({
            success: true,
            message: "Password changed successfully"
        });

    } catch (error) {
        next(error);
    }
};


exports.logout = (req, res) => {
    console.log("=== logout call ===");
    req.session.destroy((err) => {

        if (err) {
            return res.status(500).json({
                success: false,
                message: "Logout failed"
            });
        }

        res.clearCookie("connect.sid", {
            path: "/"
        });

        return res.status(200).json({
            success: true,
            message: "Logged out successfully"
        });
    });
};